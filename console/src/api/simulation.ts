import { apiRequest } from './http';
import type { SimulationRequest, SimulationResponse } from './types';

export function simulateAttribution(
  token: string,
  request: SimulationRequest
): Promise<SimulationResponse> {
  return apiRequest<SimulationResponse>('/api/v1/simulations/attribution', {
    method: 'POST',
    body: request,
    token
  });
}
