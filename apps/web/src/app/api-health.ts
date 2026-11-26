export type ApiHealth = 'checking' | 'available' | 'unavailable';

export async function getApiHealth(request: typeof fetch = fetch): Promise<Exclude<ApiHealth, 'checking'>> {
  try {
    const response = await request('/api/health', {
      cache: 'no-store',
      signal: AbortSignal.timeout(5000),
      headers: { Accept: 'application/json' },
    });
    if (!response.ok) return 'unavailable';

    const body: unknown = await response.json();
    return typeof body === 'object' && body !== null && 'status' in body && body.status === 'UP'
      ? 'available'
      : 'unavailable';
  } catch {
    return 'unavailable';
  }
}
