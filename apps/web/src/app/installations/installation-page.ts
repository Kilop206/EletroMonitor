import { DatePipe, DecimalPipe, JsonPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Organization } from '../organizations/organization';
import { apiMessage, Session } from '../session';
import { childTypes, Installation, InstallationDetails, Metadata, NodeType, nodeLabels, Revision, Schedule, ScheduleStatus, unitKinds } from './installation';
import { InstallationForm } from './installation-form';
import { days, ScheduleForm } from './schedule-form';

const editorRoles = ['SUPER_ADMIN', 'ORGANIZATION_ADMIN', 'ENERGY_MANAGER'];
const actions: Partial<Record<string, string>> = {
  CREATED: 'Cadastro', UPDATED: 'Atualização', SCHEDULE_UPDATED: 'Alteração de horário', ARCHIVED: 'Arquivamento', RESTORED: 'Restauração',
};

@Component({
  imports: [RouterLink, DatePipe, DecimalPipe, JsonPipe, InstallationForm, ScheduleForm],
  templateUrl: './installation-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InstallationPage {
  private readonly session = inject(Session);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private navigation = 0;
  private readonly organizationId = signal('');
  private readonly nodeId = signal<string | null>(null);
  protected readonly organization = signal<Organization | null>(null);
  protected readonly detail = signal<InstallationDetails | null>(null);
  protected readonly children = signal<Installation[]>([]);
  protected readonly revisions = signal<Revision[] | null>(null);
  protected readonly status = signal<ScheduleStatus | null>(null);
  protected readonly includeArchived = signal(false);
  protected readonly offset = signal(0);
  protected readonly historyOffset = signal(0);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly feedback = signal('');
  protected readonly editor = signal<'create' | 'update' | 'schedule' | null>(null);
  protected readonly pageSize = 50;
  protected readonly labels = nodeLabels;
  protected readonly dayLabels = days;
  protected readonly actionLabels = actions;
  protected readonly current = computed(() => this.detail()?.node ?? null);
  protected readonly isRoot = computed(() => this.nodeId() === null);
  protected readonly canEdit = computed(() => editorRoles.includes(this.organization()?.role ?? ''));
  protected readonly types = computed(() => childTypes[this.current()?.type ?? 'ROOT']);
  protected readonly rootLink = computed(() => ['/organizacoes', this.organizationId(), 'instalacoes']);
  protected readonly organizationLink = computed(() => ['/organizacoes', this.organizationId()]);

  constructor() {
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      this.navigation++;
      this.organizationId.set(params.get('id') ?? '');
      this.nodeId.set(params.get('nodeId'));
      this.organization.set(null);
      this.detail.set(null);
      this.children.set([]);
      this.revisions.set(null);
      this.status.set(null);
      this.offset.set(0);
      this.historyOffset.set(0);
      this.busy.set(false);
      this.editor.set(null);
      void this.load();
    });
  }

  protected nodeLink(id: string | null): string[] {
    return id ? [...this.rootLink(), id] : this.rootLink();
  }

  protected unitLabel(kind: string): string {
    return unitKinds[kind as keyof typeof unitKinds] ?? kind;
  }

  protected dayLabel(day: string): string {
    return this.dayLabels[day as keyof typeof days] ?? day;
  }

  protected chooseEditor(editor: 'create' | 'update' | 'schedule' | null): void {
    this.editor.set(editor);
    this.error.set('');
    this.feedback.set('');
  }

  protected async load(): Promise<void> {
    const navigation = this.navigation;
    this.loading.set(true);
    this.error.set('');
    this.feedback.set('');
    const id = this.nodeId();
    try {
      const [organization, detail, children] = await Promise.all([
        this.session.authorized<Organization>(this.api()),
        id ? this.session.authorized<InstallationDetails>(this.resource(id)) : Promise.resolve(null),
        this.fetchChildren(this.offset()),
      ]);
      if (navigation !== this.navigation) return;
      this.organization.set(organization);
      this.detail.set(detail);
      this.children.set(children);
    } catch (error) {
      if (navigation !== this.navigation) return;
      this.organization.set(null);
      this.detail.set(null);
      this.children.set([]);
      this.error.set(apiMessage(error));
    } finally {
      if (navigation === this.navigation) this.loading.set(false);
    }
  }

  protected page(offset: number, archived = this.includeArchived()): Promise<void> {
    return this.perform(async () => {
      const children = await this.fetchChildren(offset, archived);
      return () => {
        this.includeArchived.set(archived);
        this.offset.set(offset);
        this.children.set(children);
      };
    });
  }

  protected create(input: { type: NodeType; details: Metadata }): Promise<void> {
    return this.perform(async () => {
      const data = await this.session.authorized<InstallationDetails>(`${this.api()}/installations`, 'POST', {
        ...input, parentId: this.nodeId(),
      });
      return async () => { await this.router.navigate(this.nodeLink(data.node.id)); };
    });
  }

  protected update(details: Metadata): Promise<void> {
    return this.changeNode('PUT', '', { details }, 'Instalação atualizada.');
  }

  protected saveSchedule(schedule: Schedule | null): Promise<void> {
    return this.changeNode('PUT', '/schedule', { schedule }, 'Horário atualizado.');
  }

  protected setArchived(archive: boolean): Promise<void> {
    return this.changeNode(archive ? 'DELETE' : 'POST', archive ? '' : '/restore', undefined,
      archive ? 'Instalação arquivada.' : 'Instalação restaurada.');
  }

  protected showHistory(offset: number): Promise<void> {
    const node = this.current();
    if (!node) return Promise.resolve();
    return this.perform(async () => {
      const items = await this.fetchHistory(node.id, offset);
      return () => { this.revisions.set(items); this.historyOffset.set(offset); };
    });
  }

  protected preview(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const node = this.current();
    if (!node) return Promise.resolve();
    const fields = new FormData(event.currentTarget as HTMLFormElement);
    const date = String(fields.get('at') ?? '');
    return this.perform(async () => {
      const query = date ? `?at=${encodeURIComponent(new Date(date).toISOString())}` : '';
      const result = await this.session.authorized<ScheduleStatus>(`${this.resource(node.id)}/schedule-status${query}`);
      return () => this.status.set(result);
    });
  }

  private changeNode(method: string, suffix: string, body: object | undefined, message: string): Promise<void> {
    const node = this.current();
    if (!node) return Promise.resolve();
    return this.perform(async () => {
      const url = `${this.resource(node.id)}${suffix}${body ? '' : `?version=${node.version}`}`;
      const detail = await this.session.authorized<InstallationDetails>(url, method, body && { version: node.version, ...body });
      return () => {
        this.detail.set(detail);
        this.editor.set(null);
        this.status.set(null);
        this.revisions.set(null);
        this.feedback.set(message);
      };
    });
  }

  private async perform(operation: () => Promise<() => void | Promise<void>>): Promise<void> {
    const navigation = this.navigation;
    this.busy.set(true);
    this.error.set('');
    this.feedback.set('');
    try {
      const update = await operation();
      if (navigation === this.navigation) await update();
    } catch (error) {
      if (navigation === this.navigation) this.error.set(apiMessage(error));
    } finally {
      if (navigation === this.navigation) this.busy.set(false);
    }
  }

  private fetchChildren(offset: number, includeArchived = this.includeArchived()): Promise<Installation[]> {
    const params = new URLSearchParams({ limit: String(this.pageSize), offset: String(offset), includeArchived: String(includeArchived) });
    const parent = this.nodeId();
    if (parent) params.set('parentId', parent);
    return this.session.authorized(`${this.api()}/installations?${params}`);
  }

  private fetchHistory(id: string, offset: number): Promise<Revision[]> {
    return this.session.authorized(`${this.resource(id)}/history?limit=${this.pageSize}&offset=${offset}`);
  }

  private api(): string {
    return `/api/organizations/${encodeURIComponent(this.organizationId())}`;
  }

  private resource(id: string): string {
    return `${this.api()}/installations/${encodeURIComponent(id)}`;
  }
}
