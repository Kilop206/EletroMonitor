import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiHealth, getApiHealth } from './api-health';
import { Preferences } from './preferences';
import { Session } from './session';

@Component({
  imports: [RouterLink],
  templateUrl: './home.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Home implements OnInit {
  protected readonly preferences = inject(Preferences);
  protected readonly session = inject(Session);
  protected readonly health = signal<ApiHealth>('checking');

  ngOnInit(): void {
    void this.refreshHealth();
  }

  protected async refreshHealth(): Promise<void> {
    this.health.set('checking');
    this.health.set(await getApiHealth());
  }
}
