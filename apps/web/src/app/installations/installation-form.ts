import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { Installation, Metadata, NodeType, nodeLabels, unitKinds } from './installation';

@Component({
  selector: 'em-installation-form',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form (submit)="submit($event)">
      @if (!existing() && types().length > 1) {
        <label>Tipo de instalação
          <select name="type" [value]="type()" #selection (change)="selected.set(selection.value)">
            @for (option of types(); track option) { <option [value]="option">{{ labels[option] }}</option> }
          </select>
        </label>
      }
      <label>Nome <input name="name" [value]="existing()?.name ?? ''" maxlength="160" required></label>
      @if (type() === 'UNIT') {
        <label>Categoria da unidade
          <select name="unitKind" required>
            <option value="" [selected]="!existing()?.unitKind">Selecione</option>
            @for (kind of kinds; track kind[0]) {
              <option [value]="kind[0]" [selected]="existing()?.unitKind === kind[0]">{{ kind[1] }}</option>
            }
          </select>
        </label>
      }
      <label>Capacidade elétrica estimada (W)
        <input type="number" name="capacityWatts" min="0" max="99999999999.999" step="0.001" [value]="existing()?.capacityWatts ?? ''">
      </label>
      <label>Área (m²)
        <input type="number" name="areaM2" min="0.01" max="9999999999.99" step="0.01" [value]="existing()?.areaM2 ?? ''">
      </label>
      <label>Capacidade de ocupação (pessoas)
        <input type="number" name="occupancyCapacity" min="0" max="2147483647" step="1" [value]="existing()?.occupancyCapacity ?? ''">
      </label>
      <div class="actions">
        <button type="submit" class="primary" [disabled]="busy()">{{ existing() ? 'Salvar instalação' : 'Cadastrar instalação' }}</button>
        <button type="button" [disabled]="busy()" (click)="cancel.emit()">Cancelar</button>
      </div>
    </form>
  `,
})
export class InstallationForm {
  readonly existing = input<Installation | null>(null);
  readonly types = input.required<readonly NodeType[]>();
  readonly busy = input(false);
  readonly save = output<{ type: NodeType; details: Metadata }>();
  readonly cancel = output();
  protected readonly labels = nodeLabels;
  protected readonly kinds = Object.entries(unitKinds);
  protected readonly selected = signal('');
  protected readonly type = computed(() => this.existing()?.type
    ?? this.types().find((option) => option === this.selected()) ?? this.types()[0]);

  protected submit(event: SubmitEvent): void {
    event.preventDefault();
    const data = new FormData(event.currentTarget as HTMLFormElement);
    const type = this.type();
    const name = String(data.get('name') ?? '').trim();
    if (!type || !name) return;
    this.save.emit({
      type, details: {
        name,
        unitKind: type === 'UNIT' ? String(data.get('unitKind') ?? '') : null,
        capacityWatts: this.number(data, 'capacityWatts'),
        areaM2: this.number(data, 'areaM2'),
        occupancyCapacity: this.number(data, 'occupancyCapacity'),
      },
    });
  }

  private number(data: FormData, key: string): number | null {
    const text = data.get(key);
    return typeof text === 'string' && text !== '' ? Number(text) : null;
  }
}
