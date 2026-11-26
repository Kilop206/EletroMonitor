import { ChangeDetectionStrategy, Component, OnInit, signal } from '@angular/core';
import { ApiHealth, getApiHealth } from './api-health';

@Component({
  template: `
    <h1>Monitoramento energético</h1>
    <p class="description">Acompanhe o consumo de energia e identifique desperdícios nas suas instalações.</p>
    <section aria-labelledby="health-heading" class="system-health">
      <h2 id="health-heading">Disponibilidade do sistema</h2>
      <p role="status" class="health-status" [attr.data-health]="health()">
        @switch (health()) {
          @case ('checking') { Verificando a conexão com a API… }
          @case ('available') { API disponível }
          @case ('unavailable') { API indisponível }
        }
      </p>
      <button type="button" [disabled]="health() === 'checking'" (click)="refreshHealth()">Verificar novamente</button>
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Home implements OnInit {
  protected readonly health = signal<ApiHealth>('checking');

  ngOnInit(): void {
    void this.refreshHealth();
  }

  protected async refreshHealth(): Promise<void> {
    this.health.set('checking');
    this.health.set(await getApiHealth());
  }
}
