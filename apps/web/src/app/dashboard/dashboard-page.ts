import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { PreferenceControls, Preferences } from '../preferences';
import { ApiError, Session } from '../session';
import { DashboardChart } from './dashboard-chart';
import { DashboardCopy, dashboardCopy } from './dashboard-copy';
import {
  analyses, Analysis, calendarDays, DashboardReport, Filter, groupingFor, labelScope, latestPower,
  makePlot, period, Preset, Scope, ScopeOptions, todayInZone,
} from './dashboard-data';
import { makeCsv } from './dashboard-export';

interface Organization { id: string; name: string; timezone: string; role: string }

@Component({
  selector: 'em-dashboard',
  imports: [RouterLink, PreferenceControls, DashboardChart],
  templateUrl: './dashboard-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly session = inject(Session);
  protected readonly preferences = inject(Preferences);
  private readonly id = this.route.snapshot.paramMap.get('id') ?? '';
  private readonly endpoint = '/api/organizations/' + encodeURIComponent(this.id);
  protected readonly root = ['/organizacoes', this.id];

  protected readonly copy = computed(() => dashboardCopy[this.preferences.locale()]);
  protected readonly organization = signal<Organization | null>(null);
  protected readonly scopes = signal<ScopeOptions>({ items: [], hasMore: false });
  protected readonly scopeError = signal<keyof DashboardCopy | null>(null);
  protected readonly lookingUp = signal(false);
  protected readonly selectedScope = signal<Scope | null>(null);
  protected readonly today = signal('');
  protected readonly from = signal('');
  protected readonly through = signal('');
  protected readonly presets = ['today', 'week', 'month', 'year'] as const;
  protected readonly selectedPreset = signal<Preset | null>('week');
  protected readonly options = analyses;
  protected readonly analysis = signal<Analysis>('consumption');
  protected readonly compare = signal(false);
  protected readonly filter = signal<Filter | null>(null);
  protected readonly data = signal<DashboardReport | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<keyof DashboardCopy | null>(null);
  protected readonly message = signal<keyof DashboardCopy | null>(null);
  protected readonly setupError = signal<keyof DashboardCopy | null>(null);
  protected readonly saving = signal(false);

  protected readonly canSetTariff = computed(() => ['SUPER_ADMIN', 'ORGANIZATION_ADMIN', 'ENERGY_MANAGER'].includes(this.organization()?.role ?? ''));
  protected readonly canSetReference = computed(() => this.canSetTariff() || this.organization()?.role === 'TECHNICIAN');
  protected readonly eligibleDevices = computed(() => this.scopes().items.filter((option) => option.type === 'DEVICE' && option.installationId));
  protected readonly plot = computed(() => {
    const data = this.data();
    return data ? makePlot(this.analysis(), data, this.preferences.locale()) : null;
  });
  protected readonly hasPlot = computed(() => this.plot()?.rows.some((row) => row.value !== null || row.previous !== null) ?? false);
  protected readonly lastPower = computed(() => {
    const data = this.data();
    return data ? latestPower(data.current) : null;
  });
  protected readonly chartHint = computed(() => {
    switch (this.analysis()) {
      case 'voltage':
      case 'current':
      case 'power': return this.copy().averageHint;
      case 'peaks': return this.copy().peakHint;
      case 'spaces':
      case 'equipment': return this.copy().areaHint;
      case 'costs': return this.copy().costHint;
      default: return '';
    }
  });
  protected readonly isHourlyLimited = computed(() => {
    const filter = this.filter();
    return this.analysis() === 'hourly' && filter !== null && calendarDays(filter) > 31;
  });
  private readonly numbers = computed(() => new Intl.NumberFormat(this.preferences.locale(), { maximumFractionDigits: 3 }));
  private readonly dates = computed(() => new Intl.DateTimeFormat(this.preferences.locale(),
    { timeZone: this.organization()?.timezone, dateStyle: 'short', timeStyle: 'short' }));
  private revision = 0;

  ngOnInit(): void { void this.initialize(); }

  protected async initialize(): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    try {
      const organization = await this.session.authorized<Organization>(this.endpoint);
      this.organization.set(organization);
      await Promise.all([this.search(''), this.choosePeriod('week')]);
    } catch (error) {
      this.error.set(this.errorMessage(error));
      this.loading.set(false);
    }
  }

  protected async choosePeriod(preset: Preset): Promise<void> {
    const today = todayInZone(this.organization()?.timezone ?? 'UTC');
    this.today.set(today);
    const dates = period(preset, today);
    this.from.set(dates.from);
    this.through.set(dates.through);
    this.selectedPreset.set(preset);
    await this.load({ ...dates, scope: this.selectedScope() });
  }

  protected changeDate(boundary: 'from' | 'through', value: string): void {
    this.selectedPreset.set(null);
    (boundary === 'from' ? this.from : this.through).set(value);
  }

  protected setScope(value: string): void {
    if (value === '') { this.selectedScope.set(null); return; }
    const option = this.scopes().items.find((candidate) => candidate.id === value);
    if (option) this.selectedScope.set(option);
  }

  protected scopeName(scope: Scope): string { return labelScope(scope, this.copy()); }
  protected filteredOut(scope: Scope): boolean { return !this.scopes().items.some((item) => item.id === scope.id); }

  protected async search(name: string, event?: Event): Promise<void> {
    event?.preventDefault();
    this.lookingUp.set(true);
    this.scopeError.set(null);
    try {
      const parameters = new URLSearchParams({ search: name.trim() });
      this.scopes.set(await this.session.authorized<ScopeOptions>(this.endpoint + '/energy/dashboard/scopes?' + parameters));
    } catch (error) {
      this.scopeError.set(this.errorMessage(error));
    } finally {
      this.lookingUp.set(false);
    }
  }

  protected async apply(event: Event): Promise<void> {
    event.preventDefault();
    const filter = { from: this.from(), through: this.through(), scope: this.selectedScope() };
    const days = calendarDays(filter);
    if (!Number.isFinite(days) || days < 1 || days > 367 || filter.through > this.today()) {
      this.error.set('rangeError');
      return;
    }
    await this.load(filter);
  }

  protected async changeAnalysis(value: string): Promise<void> {
    const mode = analyses.find((analysis) => analysis === value);
    if (!mode) return;
    this.analysis.set(mode);
    const filter = this.filter();
    const result = this.data();
    if (filter && (result?.current.grouping !== groupingFor(mode, filter) ||
      (mode === 'consumption' && this.compare() && !result?.previous && !result?.comparisonLimited))) await this.load(filter);
  }

  protected async toggleComparison(): Promise<void> {
    this.compare.update((current) => !current);
    const filter = this.filter();
    if (filter) await this.load(filter);
  }

  protected async refresh(): Promise<void> {
    const filter = this.filter();
    if (filter) await this.load(filter);
    else await this.initialize();
  }

  protected number(value: number | null, suffix = ''): string {
    return value === null ? '—' : this.numbers().format(value) + (suffix ? ' ' + suffix : '');
  }

  protected money(value: number | null, currency: string | null): string {
    return value === null || currency === null ? '—' : new Intl.NumberFormat(this.preferences.locale(),
      { style: 'currency', currency, maximumFractionDigits: 4 }).format(value);
  }

  protected date(instant: string): string { return this.dates().format(new Date(instant)); }

  protected exportCsv(): void {
    const data = this.data();
    const plot = this.plot();
    const filter = this.filter();
    if (!data || !plot || !filter || !this.hasPlot()) return;
    const csv = makeCsv({
      organization: this.organization()?.name ?? this.id,
      scope: filter.scope ? this.scopeName(filter.scope) : this.copy().all,
      analysis: this.analysis(), from: data.current.from, to: data.current.to,
      timezone: data.current.timezone, simulated: data.current.simulated,
    }, plot);
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = `eletromonitor-${this.analysis()}-${filter.from}.csv`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    this.message.set('exporting');
  }

  protected async saveTariff(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const form = event.currentTarget;
    if (!(form instanceof HTMLFormElement)) return;
    const input = new FormData(form);
    const effective = new Date(String(input.get('effective')) + 'Z');
    if (!Number.isFinite(effective.valueOf())) { this.setupError.set('rangeError'); return; }
    await this.save(this.endpoint + '/energy/tariffs', 'POST', {
      effectiveAt: effective.toISOString(), ratePerKwh: Number(input.get('price')),
      currency: String(input.get('currency')).toUpperCase(),
    }, 'tariffSaved');
  }

  protected async saveReference(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const form = event.currentTarget;
    if (!(form instanceof HTMLFormElement)) return;
    const id = new FormData(form).get('device');
    const choice = this.eligibleDevices().find((device) => device.id === id);
    if (!choice?.installationId) return;
    await this.save(this.endpoint + '/energy/reference-meters/' + encodeURIComponent(choice.installationId), 'PUT',
      { deviceId: choice.id }, 'meterSaved');
  }

  private async save(path: string, method: string, body: object, success: keyof DashboardCopy): Promise<void> {
    this.saving.set(true);
    this.setupError.set(null);
    this.message.set(null);
    try {
      await this.session.authorized(path, method, body);
      await this.refresh();
      this.message.set(success);
    } catch (error) {
      this.setupError.set(this.errorMessage(error));
    } finally {
      this.saving.set(false);
    }
  }

  private async load(filter: Filter): Promise<void> {
    const request = ++this.revision;
    this.filter.set(filter);
    this.loading.set(true);
    this.error.set(null);
    this.message.set(null);
    this.data.set(null);
    const mode = this.analysis();
    const parameters = new URLSearchParams({ from: filter.from, through: filter.through,
      grouping: groupingFor(mode, filter), compare: String(mode === 'consumption' && this.compare()) });
    if (filter.scope) parameters.set(filter.scope.type === 'DEVICE' ? 'deviceId' : 'installationId', filter.scope.id);
    try {
      const report = await this.session.authorized<DashboardReport>(this.endpoint + '/energy/dashboard?' + parameters);
      if (request === this.revision) this.data.set(report);
    } catch (error) {
      if (request === this.revision) this.error.set(this.errorMessage(error));
    } finally {
      if (request === this.revision) this.loading.set(false);
    }
  }

  private errorMessage(error: unknown): keyof DashboardCopy {
    if (error instanceof ApiError) {
      if (error.status === 400) return 'rangeError';
      if (error.status === 401 || error.status === 403 || error.status === 404) return 'forbidden';
      if (error.status === 409) return 'conflict';
      if (error.status === 422) return 'limited';
    }
    return 'failure';
  }
}
