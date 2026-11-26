import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiMessage, Session } from '../session';

type Mode = 'login' | 'register' | 'confirm' | 'forgot-password' | 'reset-password';

const titles: Record<Mode, string> = {
  login: 'Entrar',
  register: 'Criar conta',
  confirm: 'Confirmar cadastro',
  'forgot-password': 'Recuperar senha',
  'reset-password': 'Redefinir senha',
};

@Component({
  imports: [RouterLink],
  templateUrl: './auth-page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AuthPage {
  private readonly session = inject(Session);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly token = this.route.snapshot.fragment ?? '';
  protected readonly mode = this.route.snapshot.data['mode'] as Mode;
  protected readonly title = titles[this.mode];
  protected readonly hasToken = /^[A-Za-z0-9_-]{43}$/.test(this.token);
  protected readonly pending = signal(false);
  protected readonly error = signal('');
  protected readonly success = signal('');

  constructor() {
    if (this.token && (this.mode === 'confirm' || this.mode === 'reset-password')) {
      history.replaceState(history.state, '', location.pathname + location.search);
    }
  }

  protected async submit(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const form = event.currentTarget as HTMLFormElement;
    const data = new FormData(form);
    const email = String(data.get('email') ?? '').trim();
    const password = String(data.get('password') ?? '');
    this.pending.set(true);
    this.error.set('');
    try {
      switch (this.mode) {
        case 'login':
          await this.session.login(email, password);
          await this.router.navigateByUrl('/organizacoes');
          break;
        case 'register':
        case 'forgot-password':
          await this.session.sendEmail(this.mode, email);
          this.success.set('Se o endereço puder receber o link, ele chegará por e-mail.');
          break;
        case 'confirm':
          await this.session.confirm('confirm', { token: this.token, displayName: String(data.get('name') ?? ''), password });
          this.success.set('Cadastro confirmado. Entre com sua nova conta.');
          break;
        case 'reset-password':
          await this.session.confirm('reset-password', { token: this.token, password });
          this.success.set('Senha alterada. Entre novamente com a nova senha.');
          break;
      }
      form.reset();
    } catch (error) {
      this.error.set(apiMessage(error));
    } finally {
      this.pending.set(false);
    }
  }
}
