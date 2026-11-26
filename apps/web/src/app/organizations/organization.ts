export interface Organization {
  id: string;
  name: string;
  timezone: string;
  role: string;
}

export interface Member {
  userId: string;
  displayName: string;
  role: string;
}

export interface AuditEvent {
  id: number;
  actorId: string;
  action: string;
  targetId: string | null;
  occurredAt: string;
}

export const organizationRoles = {
  ORGANIZATION_ADMIN: 'Administrador da organização',
  ENERGY_MANAGER: 'Gestor de energia',
  TECHNICIAN: 'Técnico',
  TEACHER: 'Professor',
  STUDENT: 'Estudante',
  VIEWER: 'Leitor',
};

export function roleLabel(role: string): string {
  return role === 'SUPER_ADMIN' ? 'Administrador da plataforma'
    : organizationRoles[role as keyof typeof organizationRoles] ?? role;
}

export function organizationForm(form: HTMLFormElement): { name: string; timezone: string } {
  const fields = new FormData(form);
  return { name: String(fields.get('name') ?? '').trim(), timezone: String(fields.get('timezone') ?? '').trim() };
}
