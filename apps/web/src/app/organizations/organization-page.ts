import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { apiMessage, Session } from '../session';
import { AuditEvent, Member, Organization, organizationForm, organizationRoles, roleLabel } from './organization';

@Component({
  imports: [RouterLink, DatePipe],
  templateUrl: './organization-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationPage implements OnInit {
  private readonly session = inject(Session);
  private readonly route = inject(ActivatedRoute);
  private readonly id = encodeURIComponent(this.route.snapshot.paramMap.get('id') ?? '');
  private readonly url = `/api/organizations/${this.id}`;
  protected readonly organization = signal<Organization | null>(null);
  protected readonly admin = computed(() => ['SUPER_ADMIN', 'ORGANIZATION_ADMIN'].includes(this.organization()?.role ?? ''));
  protected readonly members = signal<Member[]>([]);
  protected readonly events = signal<AuditEvent[]>([]);
  protected readonly loading = signal(true);
  protected readonly pending = signal(false);
  protected readonly problem = signal('');
  protected readonly feedback = signal('');
  protected readonly offset = signal(0);
  protected readonly activityOffset = signal(0);
  protected readonly pageSize = 50;
  protected readonly roles = Object.entries(organizationRoles);
  protected readonly roleLabel = roleLabel;

  ngOnInit(): void { void this.load(); }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.problem.set('');
    try {
      this.organization.set(await this.session.authorized<Organization>(this.url));
      if (this.admin()) await Promise.all([this.fetchMembers(this.offset()), this.fetchActivity(this.activityOffset())]);
    } catch (error) {
      this.organization.set(null);
      this.members.set([]);
      this.events.set([]);
      this.problem.set(apiMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected save(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const values = organizationForm(event.currentTarget as HTMLFormElement);
    return this.mutate(async () => {
      this.organization.set(await this.session.authorized<Organization>(this.url, 'PUT', values));
      await this.fetchActivity(0);
    }, 'Organização atualizada.');
  }

  protected grant(event: SubmitEvent, userId?: string): Promise<void> {
    event.preventDefault();
    const form = event.currentTarget as HTMLFormElement;
    const data = new FormData(form);
    const id = userId ?? String(data.get('userId') ?? '').trim();
    const role = String(data.get('role') ?? '');
    return this.mutate(async () => {
      await this.session.authorized<void>(`${this.url}/members/${encodeURIComponent(id)}`, 'PUT', { role });
      if (!userId) form.reset();
      await this.afterMembershipChange();
    }, 'Permissão registrada.');
  }

  protected remove(userId: string): Promise<void> {
    return this.mutate(async () => {
      await this.session.authorized<void>(`${this.url}/members/${encodeURIComponent(userId)}`, 'DELETE');
      await this.afterMembershipChange();
    }, 'Vínculo removido.');
  }

  protected page(kind: 'members' | 'activity', offset: number): Promise<void> {
    return this.mutate(() => kind === 'members' ? this.fetchMembers(offset) : this.fetchActivity(offset));
  }

  protected eventLabel(action: string): string {
    switch (action) {
      case 'ORGANIZATION_CREATED': return 'Organização criada';
      case 'ORGANIZATION_UPDATED': return 'Organização atualizada';
      case 'MEMBER_REMOVED': return 'Vínculo removido';
      case 'INSTALLATION_CREATED': return 'Instalação cadastrada';
      case 'INSTALLATION_UPDATED': return 'Instalação atualizada';
      case 'INSTALLATION_SCHEDULE_UPDATED': return 'Horário de instalação alterado';
      case 'INSTALLATION_ARCHIVED': return 'Instalação arquivada';
      case 'INSTALLATION_RESTORED': return 'Instalação restaurada';
      case 'DEVICE_CREATED': return 'Dispositivo IoT cadastrado';
      case 'ENERGY_TARIFF_CREATED': return 'Tarifa de energia cadastrada';
      case 'ENERGY_REFERENCE_SET': return 'Medidor de referência definido';
      case 'ENERGY_REFERENCE_REMOVED': return 'Medidor de referência removido';
      case 'DEVICE_UPDATED': return 'Dispositivo IoT atualizado';
      case 'DEVICE_CREDENTIAL_CHANGE_STARTED': return 'Alteração de credencial MQTT iniciada';
      case 'DEVICE_CREDENTIAL_ISSUED': return 'Credencial MQTT emitida';
      case 'DEVICE_CREDENTIAL_REVOKED': return 'Credencial MQTT revogada';
      default: return action.startsWith('MEMBER_ROLE_') ? `Papel atribuído: ${roleLabel(action.slice(12))}` : action;
    }
  }

  protected targetLabel(action: string): string {
    if (action.startsWith('DEVICE_')) return 'Dispositivo afetado';
    if (action.startsWith('INSTALLATION_')) return 'Instalação afetada';
    return 'Conta afetada';
  }

  private async afterMembershipChange(): Promise<void> {
    this.offset.set(0);
    this.activityOffset.set(0);
    await this.load();
  }

  private async fetchMembers(offset: number): Promise<void> {
    this.members.set(await this.session.authorized<Member[]>(`${this.url}/members?limit=${this.pageSize}&offset=${offset}`));
    this.offset.set(offset);
  }

  private async fetchActivity(offset: number): Promise<void> {
    this.events.set(await this.session.authorized<AuditEvent[]>(`${this.url}/activity?limit=${this.pageSize}&offset=${offset}`));
    this.activityOffset.set(offset);
  }

  private async mutate(action: () => Promise<void>, feedback = ''): Promise<void> {
    this.pending.set(true);
    this.problem.set('');
    this.feedback.set('');
    try {
      await action();
      this.feedback.set(feedback);
    } catch (error) {
      this.problem.set(apiMessage(error));
    } finally {
      this.pending.set(false);
    }
  }
}
