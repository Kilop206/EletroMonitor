import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiMessage, Session } from '../session';
import { Organization, organizationForm, roleLabel } from './organization';

@Component({
  imports: [RouterLink],
  templateUrl: './organization-list.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrganizationList implements OnInit {
  private readonly session = inject(Session);
  private readonly router = inject(Router);
  protected readonly organizations = signal<Organization[]>([]);
  protected readonly loading = signal(true);
  protected readonly listError = signal('');
  protected readonly formError = signal('');
  protected readonly saving = signal(false);
  protected readonly offset = signal(0);
  protected readonly pageSize = 50;
  protected readonly roleLabel = roleLabel;
  protected readonly adminView = inject(ActivatedRoute).snapshot.data['admin'] === true;
  protected readonly defaultZone = Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';

  ngOnInit(): void { void this.load(0); }

  protected async load(offset: number): Promise<void> {
    this.loading.set(true);
    this.listError.set('');
    try {
      const rows = await this.session.authorized<Organization[]>(`/api/organizations?limit=${this.pageSize}&offset=${offset}`);
      this.organizations.set(rows);
      this.offset.set(offset);
    } catch (error) {
      this.listError.set(apiMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected async create(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    this.saving.set(true);
    this.formError.set('');
    try {
      const organization = await this.session.authorized<Organization>('/api/organizations', 'POST',
        organizationForm(event.currentTarget as HTMLFormElement));
      await this.router.navigate(['/organizacoes', organization.id]);
    } catch (error) {
      this.formError.set(apiMessage(error));
    } finally {
      this.saving.set(false);
    }
  }
}
