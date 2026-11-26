import { ChangeDetectionStrategy, Component, computed, inject, input, OnInit, output, signal } from '@angular/core';
import { nodeLabels } from '../installations/installation';
import { apiMessage, Session } from '../session';
import { Device, DeviceInput, InstallationOption } from './device';

@Component({
  selector: 'em-device-form',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form (submit)="submit($event)">
      @if (!existing()) {
        <label>ID MQTT <input name="deviceId" required maxlength="48" pattern="[A-Z0-9][A-Z0-9_\\-]{0,47}" placeholder="ESP32-001"></label>
        <span class="description">Use letras maiúsculas, números, hífen e sublinhado. O ID é fixo após o cadastro.</span>
      }
      <label>Nome do dispositivo <input name="name" [value]="existing()?.name ?? ''" maxlength="120" required></label>
      <label>Buscar instalação <input #searchInput type="search" maxlength="160" (keydown.enter)="$event.preventDefault(); search(searchInput.value)"></label>
      <button type="button" [disabled]="searching() || busy()" (click)="search(searchInput.value)">Buscar instalações</button>
      @if (searchError()) { <p role="alert" class="error">{{ searchError() }}</p> }
      <label>Instalação associada
        <select name="installation" #selection (change)="select(selection.value)">
          <option value="" [selected]="!selected()">Sem vínculo</option>
          @for (target of choices(); track target.id) {
            <option [value]="target.id" [selected]="selected()?.id === target.id">
              {{ target.name }}{{ target.type ? ' · ' + labels[target.type] : '' }}{{ target.parentName ? ' · ' + target.parentName : '' }}
            </option>
          }
        </select>
      </label>
      <div class="actions">
        <button type="submit" class="primary" [disabled]="busy()">{{ existing() ? 'Salvar dispositivo' : 'Cadastrar dispositivo' }}</button>
        <button type="button" [disabled]="busy()" (click)="cancel.emit()">Cancelar</button>
      </div>
    </form>
  `,
})
export class DeviceForm implements OnInit {
  readonly api = input.required<string>();
  readonly existing = input<Device | null>(null);
  readonly busy = input(false);
  readonly save = output<DeviceInput>();
  readonly cancel = output();
  private readonly session = inject(Session);
  private readonly targets = signal<InstallationOption[]>([]);
  protected readonly selected = signal<InstallationOption | null>(null);
  protected readonly searchError = signal('');
  protected readonly searching = signal(false);
  protected readonly labels = nodeLabels;
  protected readonly choices = computed(() => {
    const selected = this.selected();
    const results = this.targets();
    return selected && !results.some((option) => option.id === selected.id) ? [selected, ...results] : results;
  });

  ngOnInit(): void {
    const existing = this.existing();
    if (existing?.installationId) this.selected.set({ id: existing.installationId, name: existing.installationName ?? '', type: null, parentName: null });
    void this.search('');
  }

  protected async search(query: string): Promise<void> {
    if (this.searching()) return;
    this.searching.set(true);
    this.searchError.set('');
    try {
      this.targets.set(await this.session.authorized<InstallationOption[]>(`${this.api()}/installation-options?search=${encodeURIComponent(query.trim())}`));
    } catch (error) {
      this.searchError.set(apiMessage(error));
    } finally {
      this.searching.set(false);
    }
  }

  protected select(id: string): void {
    this.selected.set(this.choices().find((target) => target.id === id) ?? null);
  }

  protected submit(event: SubmitEvent): void {
    event.preventDefault();
    const fields = new FormData(event.currentTarget as HTMLFormElement);
    this.save.emit({
      deviceId: this.existing()?.deviceId ?? String(fields.get('deviceId') ?? ''),
      name: String(fields.get('name') ?? '').trim(),
      installationId: this.selected()?.id ?? null,
    });
  }
}
