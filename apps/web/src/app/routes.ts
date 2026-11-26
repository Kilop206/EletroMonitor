import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { Home } from './home';
import { Session } from './session';

const authenticated: CanActivateFn = async () => {
  const session = inject(Session);
  const router = inject(Router);
  await session.ready();
  return session.profile() !== null || router.parseUrl('/entrar');
};

const authPage = () => import('./identity/auth-page').then((module) => module.AuthPage);
const organizationList = () => import('./organizations/organization-list').then((module) => module.OrganizationList);
const installationPage = () => import('./installations/installation-page').then((module) => module.InstallationPage);
const devicePage = () => import('./devices/device-page').then((module) => module.DevicePage);

const platformAdmin: CanActivateFn = async () => {
  const session = inject(Session);
  const router = inject(Router);
  await session.ready();
  const profile = session.profile();
  return profile?.superAdmin === true || router.parseUrl(profile ? '/organizacoes' : '/entrar');
};

export const routes: Routes = [
  { path: '', component: Home, title: 'EletroMonitor' },
  { path: 'entrar', loadComponent: authPage, data: { mode: 'login' }, title: 'Entrar | EletroMonitor' },
  { path: 'cadastro', loadComponent: authPage, data: { mode: 'register' }, title: 'Criar conta | EletroMonitor' },
  { path: 'confirmar', loadComponent: authPage, data: { mode: 'confirm' }, title: 'Confirmar cadastro | EletroMonitor' },
  { path: 'recuperar-senha', loadComponent: authPage, data: { mode: 'forgot-password' }, title: 'Recuperar senha | EletroMonitor' },
  { path: 'nova-senha', loadComponent: authPage, data: { mode: 'reset-password' }, title: 'Redefinir senha | EletroMonitor' },
  { path: 'perfil', canActivate: [authenticated], title: 'Perfil | EletroMonitor', loadComponent: () => import('./identity/profile-page').then((module) => module.ProfilePage) },
  { path: 'organizacoes', canActivate: [authenticated], title: 'Organizações | EletroMonitor', loadComponent: organizationList },
  { path: 'administracao', canActivate: [platformAdmin], title: 'Administração | EletroMonitor', loadComponent: organizationList, data: { admin: true } },
  { path: 'organizacoes/:id/painel', canActivate: [authenticated], title: 'Painel energético | EletroMonitor', loadComponent: () => import('./dashboard/dashboard-page').then((module) => module.DashboardPage) },
  { path: 'organizacoes/:id/instalacoes/:nodeId', canActivate: [authenticated], title: 'Instalação | EletroMonitor', loadComponent: installationPage },
  { path: 'organizacoes/:id/instalacoes', canActivate: [authenticated], title: 'Instalações | EletroMonitor', loadComponent: installationPage },
  { path: 'organizacoes/:id/dispositivos/:deviceId', canActivate: [authenticated], title: 'Dispositivo IoT | EletroMonitor', loadComponent: devicePage },
  { path: 'organizacoes/:id/dispositivos', canActivate: [authenticated], title: 'Dispositivos IoT | EletroMonitor', loadComponent: devicePage },
  { path: 'organizacoes/:id', canActivate: [authenticated], title: 'Organização | EletroMonitor', loadComponent: () => import('./organizations/organization-page').then((module) => module.OrganizationPage) },
  { path: '**', redirectTo: '' },
];
