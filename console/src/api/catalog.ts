import { apiRequest, withQuery } from './http';
import type {
  EventType,
  EventTypeInput,
  EventTypeUpdateInput,
  LinkInput,
  Partner,
  PartnerInput,
  PartnerUpdateInput,
  Program,
  ProgramInput,
  ProgramUpdateInput,
  TrackingLink
} from './types';

export const catalogApi = {
  programs: (token: string) => apiRequest<Program[]>('/api/v1/programs', { token }),

  createProgram: (token: string, input: ProgramInput) =>
    apiRequest<Program>('/api/v1/programs', { method: 'POST', body: input, token }),

  updateProgram: (token: string, id: number, input: ProgramUpdateInput) =>
    apiRequest<Program>(`/api/v1/programs/${id}`, { method: 'PUT', body: input, token }),

  partners: (token: string, program: string) =>
    apiRequest<Partner[]>(withQuery('/api/v1/partners', { program }), { token }),

  createPartner: (token: string, input: PartnerInput) =>
    apiRequest<Partner>('/api/v1/partners', { method: 'POST', body: input, token }),

  updatePartner: (token: string, id: number, input: PartnerUpdateInput) =>
    apiRequest<Partner>(`/api/v1/partners/${id}`, { method: 'PUT', body: input, token }),

  eventTypes: (token: string, program: string) =>
    apiRequest<EventType[]>(withQuery('/api/v1/event-types', { program }), { token }),

  createEventType: (token: string, input: EventTypeInput) =>
    apiRequest<EventType>('/api/v1/event-types', { method: 'POST', body: input, token }),

  updateEventType: (token: string, id: number, input: EventTypeUpdateInput) =>
    apiRequest<EventType>(`/api/v1/event-types/${id}`, { method: 'PUT', body: input, token }),

  links: (token: string, program: string) =>
    apiRequest<TrackingLink[]>(withQuery('/api/v1/links', { program }), { token }),

  createLink: (token: string, input: LinkInput) =>
    apiRequest<TrackingLink>('/api/v1/links', { method: 'POST', body: input, token })
};
