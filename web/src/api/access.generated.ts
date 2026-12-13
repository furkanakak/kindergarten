/**
 * Bu dosya scripts/generate-api.mjs tarafından ../api/openapi.json'dan üretilir. Elle düzenlenmez.
 * Arayüz bu tabloyu yalnızca neyin gösterileceğine karar vermek için kullanır; yetkiyi sunucu denetler.
 */
import type { Feature, Permission, Role } from "./schema";

export interface EndpointRule {
  authenticated: boolean;
  roles: readonly Role[] | null;
  permission: Permission | null;
  feature: Feature | null;
}

export const endpointAccess = {
  "POST /api/auth/login": {"authenticated":false,"roles":null,"permission":null,"feature":null},
  "GET /api/auth/invites/{code}": {"authenticated":false,"roles":null,"permission":null,"feature":null},
  "POST /api/auth/invites/redeem": {"authenticated":false,"roles":null,"permission":null,"feature":null},
  "GET /api/organizations/{organizationId}/branding": {"authenticated":false,"roles":null,"permission":null,"feature":null},
  "GET /api/me": {"authenticated":true,"roles":null,"permission":null,"feature":null},
  "POST /api/me/devices": {"authenticated":true,"roles":null,"permission":null,"feature":null},
  "GET /api/legal/documents": {"authenticated":true,"roles":null,"permission":null,"feature":null},
  "POST /api/legal/documents": {"authenticated":true,"roles":null,"permission":"SETTINGS","feature":null},
  "POST /api/legal/decisions": {"authenticated":true,"roles":null,"permission":null,"feature":null},
  "GET /api/organization/settings": {"authenticated":true,"roles":null,"permission":"SETTINGS","feature":null},
  "PUT /api/organization/features": {"authenticated":true,"roles":null,"permission":"SETTINGS","feature":null},
  "GET /api/groups": {"authenticated":true,"roles":null,"permission":null,"feature":null},
  "GET /api/groups/{groupId}/participants": {"authenticated":true,"roles":["ADMIN","TEACHER","STAFF","DRIVER"],"permission":null,"feature":null},
  "GET /api/participants/{participantId}": {"authenticated":true,"roles":null,"permission":null,"feature":null},
  "POST /api/participants": {"authenticated":true,"roles":null,"permission":"ENROLLMENT","feature":null},
  "POST /api/invites": {"authenticated":true,"roles":null,"permission":"ENROLLMENT","feature":null},
  "GET /api/participants/{participantId}/invites": {"authenticated":true,"roles":null,"permission":"ENROLLMENT","feature":null},
  "GET /api/participants/{participantId}/today": {"authenticated":true,"roles":null,"permission":null,"feature":null},
  "GET /api/groups/{groupId}/attendance": {"authenticated":true,"roles":["ADMIN","TEACHER","DRIVER"],"permission":null,"feature":"ATTENDANCE"},
  "PUT /api/groups/{groupId}/attendance": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"ATTENDANCE"},
  "POST /api/participants/{participantId}/absence": {"authenticated":true,"roles":["GUARDIAN"],"permission":null,"feature":"ATTENDANCE"},
  "GET /api/groups/{groupId}/daily-reports": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"DAILY_REPORT"},
  "PUT /api/groups/{groupId}/daily-reports": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"DAILY_REPORT"},
  "GET /api/participants/{participantId}/daily-reports": {"authenticated":true,"roles":null,"permission":null,"feature":"DAILY_REPORT"},
  "GET /api/participants/{participantId}/medications": {"authenticated":true,"roles":null,"permission":null,"feature":"MEDICATION"},
  "POST /api/participants/{participantId}/medications": {"authenticated":true,"roles":["GUARDIAN","ADMIN"],"permission":null,"feature":"MEDICATION"},
  "GET /api/groups/{groupId}/medication-doses": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"MEDICATION"},
  "POST /api/medications/{medicationId}/doses": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"MEDICATION"},
  "POST /api/media/uploads": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"MEDIA"},
  "POST /api/media/{mediaId}/complete": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"MEDIA"},
  "GET /api/media": {"authenticated":true,"roles":null,"permission":null,"feature":"MEDIA"},
  "GET /api/announcements": {"authenticated":true,"roles":null,"permission":null,"feature":"ANNOUNCEMENTS"},
  "POST /api/announcements": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"ANNOUNCEMENTS"},
  "GET /api/events": {"authenticated":true,"roles":null,"permission":null,"feature":"EVENTS"},
  "POST /api/events": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"EVENTS"},
  "GET /api/events/{eventId}/consents": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"EVENTS"},
  "POST /api/events/{eventId}/consents": {"authenticated":true,"roles":["GUARDIAN"],"permission":null,"feature":"EVENTS"},
  "GET /api/menus": {"authenticated":true,"roles":null,"permission":null,"feature":"MENU"},
  "PUT /api/menus": {"authenticated":true,"roles":null,"permission":"MENU","feature":"MENU"},
  "GET /api/groups/{groupId}/handovers": {"authenticated":true,"roles":["ADMIN","TEACHER","DRIVER"],"permission":null,"feature":"HANDOVER"},
  "GET /api/participants/{participantId}/handovers": {"authenticated":true,"roles":null,"permission":null,"feature":"HANDOVER"},
  "POST /api/participants/{participantId}/handovers": {"authenticated":true,"roles":["ADMIN","TEACHER","DRIVER"],"permission":null,"feature":"HANDOVER"},
  "GET /api/polls": {"authenticated":true,"roles":null,"permission":null,"feature":"POLLS"},
  "POST /api/polls": {"authenticated":true,"roles":["ADMIN","TEACHER"],"permission":null,"feature":"POLLS"},
  "POST /api/polls/{pollId}/votes": {"authenticated":true,"roles":["GUARDIAN"],"permission":null,"feature":"POLLS"},
  "GET /api/threads": {"authenticated":true,"roles":["ADMIN","TEACHER","GUARDIAN"],"permission":null,"feature":"MESSAGES"},
  "POST /api/threads": {"authenticated":true,"roles":["ADMIN","TEACHER","GUARDIAN"],"permission":null,"feature":"MESSAGES"},
  "GET /api/threads/{threadId}/messages": {"authenticated":true,"roles":["ADMIN","TEACHER","GUARDIAN"],"permission":null,"feature":"MESSAGES"},
  "POST /api/threads/{threadId}/messages": {"authenticated":true,"roles":["ADMIN","TEACHER","GUARDIAN"],"permission":null,"feature":"MESSAGES"},
  "GET /api/fees/periods": {"authenticated":true,"roles":null,"permission":"FEES","feature":"FEES"},
  "POST /api/fees/periods": {"authenticated":true,"roles":null,"permission":"FEES","feature":"FEES"},
  "GET /api/fees/charges": {"authenticated":true,"roles":null,"permission":"FEES","feature":"FEES"},
  "POST /api/fees/charges/{chargeId}/payment": {"authenticated":true,"roles":null,"permission":"FEES","feature":"FEES"},
  "GET /api/fees/templates": {"authenticated":true,"roles":null,"permission":"FEES","feature":"FEES"},
  "POST /api/fees/reminders": {"authenticated":true,"roles":null,"permission":"FEES","feature":"FEES"},
  "GET /api/participants/{participantId}/fees": {"authenticated":true,"roles":["GUARDIAN"],"permission":null,"feature":"FEES"},
  "GET /api/notifications": {"authenticated":true,"roles":null,"permission":null,"feature":null},
  "POST /api/notifications/read": {"authenticated":true,"roles":null,"permission":null,"feature":null},
} as const satisfies Record<string, EndpointRule>;

export type Endpoint = keyof typeof endpointAccess;
