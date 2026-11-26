import { NodeType } from '../installations/installation';

export interface Device {
  id: string;
  deviceId: string;
  name: string;
  installationId: string | null;
  installationName: string | null;
  credentialState: 'PENDING' | 'ACTIVE' | 'REVOKED' | 'RECONCILIATION_REQUIRED';
  version: number;
  credentialChangedAt: string | null;
}

export interface DeviceInput { deviceId: string; name: string; installationId: string | null }
export interface DeviceSettings { brokerEnabled: boolean; canManage: boolean }
export interface DeviceConnection { state: 'ONLINE' | 'OFFLINE' | 'UNKNOWN'; checkedAt: string }
export interface InstallationOption { id: string; name: string; type: NodeType | null; parentName: string | null }

export interface DeviceCredentials {
  device: Device;
  host: string;
  port: number;
  username: string;
  clientId: string;
  password: string;
  topicPrefix: string;
}
