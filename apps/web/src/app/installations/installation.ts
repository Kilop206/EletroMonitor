export type NodeType = 'UNIT' | 'BUILDING' | 'FLOOR' | 'SPACE' | 'CIRCUIT' | 'EQUIPMENT';

export const nodeLabels: Record<NodeType, string> = {
  UNIT: 'Unidade', BUILDING: 'Edifício', FLOOR: 'Andar', SPACE: 'Ambiente', CIRCUIT: 'Circuito', EQUIPMENT: 'Equipamento',
};

export const unitKinds = {
  SCHOOL: 'Escola', UNIVERSITY: 'Universidade', RESIDENTIAL: 'Residência', OFFICE: 'Escritório', COMMERCIAL: 'Comércio',
  INDUSTRIAL: 'Indústria', LABORATORY: 'Laboratório', MIXED: 'Uso misto', OTHER: 'Outra categoria',
};

export const childTypes: Record<NodeType | 'ROOT', readonly NodeType[]> = {
  ROOT: ['UNIT'], UNIT: ['BUILDING'], BUILDING: ['FLOOR', 'SPACE'], FLOOR: ['SPACE'], SPACE: ['CIRCUIT', 'EQUIPMENT'],
  CIRCUIT: ['EQUIPMENT'], EQUIPMENT: [],
};

export interface Metadata {
  name: string;
  unitKind: string | null;
  capacityWatts: number | null;
  areaM2: number | null;
  occupancyCapacity: number | null;
}

export interface Installation extends Metadata {
  id: string;
  parentId: string | null;
  type: NodeType;
  version: number;
  archivedAt: string | null;
}

export interface Window {
  day: string;
  opensAt: string;
  closesAt: string;
}

export interface ExceptionDay {
  date: string;
  closed: boolean;
  opensAt: string | null;
  closesAt: string | null;
}

export interface Schedule {
  weekly: Window[];
  exceptions: ExceptionDay[];
}

export interface InstallationDetails {
  node: Installation;
  schedule: Schedule | null;
}

export interface ScheduleStatus {
  state: 'OPEN' | 'CLOSED' | 'UNCONFIGURED';
  sourceId: string | null;
  timezone: string;
  at: string;
}

export interface Revision {
  id: number;
  actorId: string;
  action: string;
  occurredAt: string;
  previous: Record<string, unknown> | null;
  current: Record<string, unknown>;
}
