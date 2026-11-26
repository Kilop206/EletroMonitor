import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { apiMessage, Session } from '../session';

@Component({
  imports: [RouterLink],
  template: `
    <h1>Perfil</h1>
    @if (session.profile(); as profile) {
      <dl class="profile">
        <dt>Nome de exibição</dt><dd>{{ profile.displayName }}</dd>
        <dt>E-mail</dt><dd>{{ profile.email }}</dd>
        <dt>ID da conta</dt><dd><code>{{ profile.id }}</code></dd>
        @if (profile.superAdmin) { <dt>Papel global</dt><dd>Administrador da plataforma</dd> }
      </dl>
      <p class="description">Compartilhe o ID com o administrador de uma organização para receber acesso.</p>
      <p><a routerLink="/recuperar-senha">Redefinir minha senha</a></p>
      @if (error()) { <p role="alert" class="error">{{ error() }}</p> }
      <button type="button" [disabled]="signingOut()" (click)="logout()">Encerrar sessão</button>
    } @else {
      <p><a routerLink="/entrar">Entre novamente para consultar o perfil.</a></p>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProfilePage {
  protected readonly session = inject(Session);
  private readonly router = inject(Router);
  protected readonly signingOut = signal(false);
  protected readonly error = signal('');

  protected async logout(): Promise<void> {
    this.signingOut.set(true);
    this.error.set('');
    try {
      await this.session.logout();
      await this.router.navigateByUrl('/entrar');
    } catch (error) {
      this.error.set(apiMessage(error));
    } finally {
      this.signingOut.set(false);
    }
  }
}
