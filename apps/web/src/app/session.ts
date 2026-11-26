import { Injectable, signal } from '@angular/core';

export interface Profile {
  id: string;
  email: string;
  displayName: string;
  superAdmin: boolean;
}

export class ApiError extends Error {
  constructor(readonly status: number) {
    super('Falha na solicitação à API');
  }
}

const sessionHeader = { 'X-EletroMonitor-Session': '1' };
interface AccessGrant { accessToken: string; userId: string }

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    ...init,
    credentials: 'same-origin',
    cache: 'no-store',
    signal: AbortSignal.timeout(12_000),
  });
  if (!response.ok) throw new ApiError(response.status);
  return (response.status === 204 || response.status === 202 ? undefined : await response.json()) as T;
}

function json(method: string, body: object): RequestInit {
  return { method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) };
}

@Injectable({ providedIn: 'root' })
export class Session {
  private readonly currentProfile = signal<Profile | null>(null);
  readonly profile = this.currentProfile.asReadonly();
  private token: string | null = null;
  private initial?: Promise<void>;
  private refreshing?: Promise<string>;

  ready(): Promise<void> {
    this.initial ??= this.fetchProfile().catch(() => undefined);
    return this.initial;
  }

  async login(email: string, password: string): Promise<void> {
    await this.ready();
    await this.withSessionLock(async () => {
      const result = await request<AccessGrant>('/api/auth/login', json('POST', { email, password }));
      this.token = result.accessToken;
    });
    await this.fetchProfile();
  }

  async logout(): Promise<void> {
    await this.withSessionLock(() => request('/api/auth/logout', { method: 'POST', headers: sessionHeader }));
    this.token = null;
    this.currentProfile.set(null);
  }

  sendEmail(action: 'register' | 'forgot-password', email: string): Promise<void> {
    return request(`/api/auth/${action}`, json('POST', { email }));
  }

  confirm(action: 'confirm' | 'reset-password', payload: object): Promise<void> {
    return request(`/api/auth/${action}`, json('POST', payload));
  }

  async authorized<T>(path: string, method = 'GET', body?: object): Promise<T> {
    const token = this.token ?? await this.refresh();
    try {
      return await this.bearer<T>(path, token, method, body);
    } catch (error) {
      if (!(error instanceof ApiError) || error.status !== 401) throw error;
      return this.bearer<T>(path, this.token !== token && this.token ? this.token : await this.refresh(), method, body);
    }
  }

  private async fetchProfile(): Promise<void> {
    this.currentProfile.set(await this.authorized<Profile>('/api/auth/me'));
  }

  private bearer<T>(path: string, token: string, method: string, body?: object): Promise<T> {
    const options = body ? json(method, body) : { method };
    const headers = new Headers(options.headers);
    headers.set('Authorization', `Bearer ${token}`);
    return request(path, { ...options, headers });
  }

  private refresh(): Promise<string> {
    this.refreshing ??= this.withSessionLock(async () => {
      const result = await request<AccessGrant | undefined>('/api/auth/refresh', { method: 'POST', headers: sessionHeader });
      const profile = this.currentProfile();
      if (!result || (profile && profile.id !== result.userId)) throw new ApiError(401);
      this.token = result.accessToken;
      return result.accessToken;
    }).catch((error: unknown) => {
      if (error instanceof ApiError && error.status === 401) {
        this.token = null;
        this.currentProfile.set(null);
      }
      throw error;
    }).finally(() => { this.refreshing = undefined; });
    return this.refreshing;
  }

  private async withSessionLock<T>(operation: () => Promise<T>): Promise<T> {
    return navigator.locks ? await navigator.locks.request('eletromonitor-session', operation) : await operation();
  }
}

export function apiMessage(error: unknown): string {
  if (error instanceof ApiError) {
    switch (error.status) {
      case 400: return 'Confira os dados informados e tente novamente.';
      case 401: return 'Credenciais inválidas ou sessão expirada.';
      case 403: return 'Sua conta não tem permissão para esta operação.';
      case 404: return 'O registro não existe ou está fora das suas permissões.';
      case 409: return 'A operação conflita com o estado atual. Confira os dados e as permissões.';
      case 429: return 'Muitas tentativas. Aguarde um minuto e tente novamente.';
      case 503: return 'Serviço temporariamente indisponível.';
    }
  }
  return 'Não foi possível concluir a operação. Tente novamente.';
}
