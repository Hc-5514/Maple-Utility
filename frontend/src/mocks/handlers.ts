import { http, HttpResponse } from 'msw'
import { adminHandlers } from './handlers/admin'
import { authHandlers } from './handlers/auth'
import { apiKeyHandlers } from './handlers/apiKey'
import { dataContextHandlers } from './handlers/dataContext'
import { characterHandlers } from './handlers/character'
import { schedulerHandlers } from './handlers/scheduler'
import { bossHandlers } from './handlers/boss'
import { huntingHandlers } from './handlers/hunting'
import { statsHandlers } from './handlers/stats'

export const handlers = [
  http.get('/api/v1/health', () => HttpResponse.json({ success: true, data: 'ok' })),
  ...adminHandlers,
  ...authHandlers,
  ...apiKeyHandlers,
  ...dataContextHandlers,
  ...characterHandlers,
  ...schedulerHandlers,
  ...bossHandlers,
  ...huntingHandlers,
  ...statsHandlers,
]
