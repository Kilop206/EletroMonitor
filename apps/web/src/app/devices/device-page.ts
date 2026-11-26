import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiMessage, Session } from '../session';
import { Device, DeviceConnection, DeviceCredentials, DeviceInput, DeviceSettings } from './device';
import { DeviceForm } from './device-form';

@Component({
  imports: [DatePipe, RouterLink, DeviceForm],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './device-page.html',
})
export class DevicePage {
  private readonly session = inject(Session);
  private readonly router = inject(Router);
  private generation = 0;
  private readonly organizationId = signal('');
  private readonly deviceId = signal<string | null>(null);
  protected readonly api = computed(() => `/api/organizations/${encodeURIComponent(this.organizationId())}/devices`);
  protected readonly rootLink = computed(() => ['/organizacoes', this.organizationId(), 'dispositivos']);
  protected readonly organizationLink = computed(() => ['/organizacoes', this.organizationId()]);
  protected readonly settings = signal<DeviceSettings | null>(null);
  protected readonly devices = signal<Device[]>([]);
  protected readonly device = signal<Device | null>(null);
  protected readonly connection = signal<DeviceConnection | null>(null);
  protected readonly credentials = signal<DeviceCredentials | null>(null);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly editing = signal(false);
  protected readonly error = signal('');
  protected readonly feedback = signal('');
  protected readonly offset = signal(0);
  protected readonly pageSize = 50;
  protected readonly credentialLabels = {
    PENDING: 'Aguardando credencial', ACTIVE: 'Credencial ativa', REVOKED: 'Credencial revogada', RECONCILIATION_REQUIRED: 'Requer confirmação no broker',
  };
  protected readonly connectionLabels = { ONLINE: 'Conectado', OFFLINE: 'Desconectado', UNKNOWN: 'Estado não confirmado' };

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      this.generation++;
      this.organizationId.set(params.get('id') ?? '');
      this.deviceId.set(params.get('deviceId'));
      this.device.set(null);
      this.settings.set(null);
      this.offset.set(0);
      this.credentials.set(null);
      this.connection.set(null);
      this.editing.set(false);
      this.busy.set(false);
      void this.load();
    });
  }

  protected installationLink(id: string): string[] { return ['/organizacoes', this.organizationId(), 'instalacoes', id]; }

  protected async load(offset = this.offset()): Promise<void> {
    const generation = this.generation;
    const api = this.api();
    const id = this.deviceId();
    this.loading.set(true);
    this.error.set('');
    this.feedback.set('');
    try {
      const settings = await this.session.authorized<DeviceSettings>(`${api}/settings`);
      if (id) {
        const device = await this.session.authorized<Device>(`${api}/${encodeURIComponent(id)}`);
        if (generation === this.generation) this.device.set(device);
      } else {
        const devices = await this.session.authorized<Device[]>(`${api}?limit=${this.pageSize}&offset=${offset}`);
        if (generation === this.generation) { this.devices.set(devices); this.offset.set(offset); }
      }
      if (generation === this.generation) this.settings.set(settings);
    } catch (error) {
      if (generation === this.generation) { this.settings.set(null); this.error.set(apiMessage(error)); }
    } finally {
      if (generation === this.generation) this.loading.set(false);
    }
  }

  protected save(input: DeviceInput): Promise<void> {
    const current = this.device();
    return this.perform(async () => {
      if (!current) {
        const created = await this.session.authorized<Device>(this.api(), 'POST', input);
        return async () => { await this.router.navigate([...this.rootLink(), created.id]); };
      }
      const updated = await this.session.authorized<Device>(this.resource(current), 'PUT', {
        name: input.name, installationId: input.installationId, version: current.version,
      });
      return () => { this.device.set(updated); this.editing.set(false); this.feedback.set('Dispositivo atualizado.'); };
    });
  }

  protected issue(): Promise<void> {
    this.credentials.set(null);
    return this.changeCredentials(async (device, url) => {
      const credentials = await this.session.authorized<DeviceCredentials>(url, 'POST', { version: device.version });
      return () => { this.device.set(credentials.device); this.credentials.set(credentials); };
    });
  }

  protected revoke(): Promise<void> {
    this.credentials.set(null);
    return this.changeCredentials(async (device, url) => {
      const updated = await this.session.authorized<Device>(`${url}?version=${device.version}`, 'DELETE');
      return () => { this.device.set(updated); this.feedback.set('Credencial revogada no broker.'); };
    });
  }

  protected checkConnection(): Promise<void> {
    const device = this.device();
    if (!device) return Promise.resolve();
    this.connection.set(null);
    return this.perform(async () => {
      const connection = await this.session.authorized<DeviceConnection>(`${this.resource(device)}/connection`);
      return () => this.connection.set(connection);
    });
  }

  private changeCredentials(operation: (device: Device, url: string) => Promise<() => void>): Promise<void> {
    const device = this.device();
    if (!device) return Promise.resolve();
    const resource = this.resource(device);
    const generation = this.generation;
    this.connection.set(null);
    return this.perform(async () => {
      try {
        return await operation(device, `${resource}/credentials`);
      } catch (error) {
        const fresh = await this.session.authorized<Device>(resource).catch(() => null);
        if (fresh && generation === this.generation) this.device.set(fresh);
        throw error;
      }
    });
  }

  private async perform(action: () => Promise<() => void | Promise<void>>): Promise<void> {
    const generation = this.generation;
    this.busy.set(true);
    this.error.set('');
    this.feedback.set('');
    try {
      const change = await action();
      if (generation === this.generation) await change();
    } catch (error) {
      if (generation === this.generation) this.error.set(apiMessage(error));
    } finally {
      if (generation === this.generation) this.busy.set(false);
    }
  }

  private resource(device: Device): string { return `${this.api()}/${device.id}`; }
}
