import { ChangeDetectionStrategy, Component, inject, Injectable, signal } from '@angular/core';

export type Locale = 'pt-BR' | 'en-US';
export type Theme = 'system' | 'light' | 'dark';

function stored(key: string): string | null {
  try { return localStorage.getItem(key); } catch { return null; }
}

@Injectable({ providedIn: 'root' })
export class Preferences {
  readonly locale = signal<Locale>(stored('em-locale') === 'en-US' ? 'en-US' : 'pt-BR');
  readonly theme = signal<Theme>('system');
  readonly dark = signal(false);

  constructor() {
    const theme = stored('em-theme');
    if (theme === 'light' || theme === 'dark') this.theme.set(theme);
    this.applyTheme();
    document.documentElement.lang = this.locale();
    matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => this.applyTheme());
  }

  setLocale(locale: string): void {
    if (locale !== 'pt-BR' && locale !== 'en-US') return;
    this.locale.set(locale);
    document.documentElement.lang = locale;
    this.persist('em-locale', locale);
  }

  setTheme(theme: string): void {
    if (theme !== 'system' && theme !== 'light' && theme !== 'dark') return;
    this.theme.set(theme);
    this.applyTheme();
    this.persist('em-theme', theme);
  }

  private applyTheme(): void {
    const dark = this.theme() === 'dark' || (this.theme() === 'system' && matchMedia('(prefers-color-scheme: dark)').matches);
    this.dark.set(dark);
    document.documentElement.dataset['theme'] = dark ? 'dark' : 'light';
  }

  private persist(key: string, value: string): void {
    try { localStorage.setItem(key, value); } catch { /* Preferences remain available for the session. */ }
  }
}

@Component({
  selector: 'em-preferences',
  template: `
    <div class="preference-controls">
      <label>
        <span>{{ preferences.locale() === 'pt-BR' ? 'Idioma' : 'Language' }}</span>
        <select #locale [value]="preferences.locale()" (change)="preferences.setLocale(locale.value)">
          <option value="pt-BR">Português</option><option value="en-US">English</option>
        </select>
      </label>
      <label>
        <span>{{ preferences.locale() === 'pt-BR' ? 'Tema' : 'Theme' }}</span>
        <select #theme [value]="preferences.theme()" (change)="preferences.setTheme(theme.value)">
          <option value="system">{{ preferences.locale() === 'pt-BR' ? 'Sistema' : 'System' }}</option>
          <option value="light">{{ preferences.locale() === 'pt-BR' ? 'Claro' : 'Light' }}</option>
          <option value="dark">{{ preferences.locale() === 'pt-BR' ? 'Escuro' : 'Dark' }}</option>
        </select>
      </label>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PreferenceControls {
  protected readonly preferences = inject(Preferences);
}
