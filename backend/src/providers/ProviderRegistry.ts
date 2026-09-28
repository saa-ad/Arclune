import { BaseMusicProvider } from './BaseMusicProvider';
import { ProviderInfo } from '../types';

export class ProviderRegistry {
  private providers = new Map<string, BaseMusicProvider>();

  register(provider: BaseMusicProvider): void {
    this.providers.set(provider.providerId.toLowerCase(), provider);
  }

  get(providerId: string): BaseMusicProvider | undefined {
    return this.providers.get(providerId.toLowerCase());
  }

  has(providerId: string): boolean {
    return this.providers.has(providerId.toLowerCase());
  }

  list(): ProviderInfo[] {
    return Array.from(this.providers.values()).map(p => ({
      providerId: p.providerId,
      name: p.providerName,
      capabilities: p.supportedCapabilities
    }));
  }

  getDefault(): BaseMusicProvider {
    const first = this.providers.values().next().value;
    if (!first) {
      throw new Error('No music providers registered in ProviderRegistry');
    }
    return first;
  }
}
