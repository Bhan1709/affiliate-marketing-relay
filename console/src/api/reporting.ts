import { apiRequest, withQuery } from './http';
import type {
  ConversionDetail,
  ConversionsPage,
  EfficacyReport,
  FailedOutboxNote,
  PartnerLeaderboard
} from './types';

export interface ConversionFilters {
  program: string;
  status?: string;
  eventTypeId?: string;
  partnerId?: string;
  from?: string;
  to?: string;
  q?: string;
  page?: number;
  pageSize?: number;
}

export const reportingApi = {
  efficacy: (token: string, program: string, days: number) =>
    apiRequest<EfficacyReport>(
      withQuery('/api/v1/reports/efficacy', { program, days }),
      { token }
    ),

  partners: (token: string, program: string) =>
    apiRequest<PartnerLeaderboard>(withQuery('/api/v1/reports/partners', { program }), { token }),

  failedOutbox: (token: string, program?: string) =>
    apiRequest<FailedOutboxNote[]>(withQuery('/api/v1/outbox/failed', { program }), { token }),

  conversions: (token: string, filters: ConversionFilters) =>
    apiRequest<ConversionsPage>(
      withQuery('/api/v1/conversions', { ...filters }),
      { token }
    ),

  conversion: (token: string, id: number | string) =>
    apiRequest<ConversionDetail>(`/api/v1/conversions/${encodeURIComponent(String(id))}`, {
      token
    })
};
