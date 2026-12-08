import http from 'k6/http';
import { check, sleep } from 'k6';
import { BASE_URL, getManagerEmail, login, authHeaders } from './lib.js';

export const options = {
    insecureSkipTLSVerify: true,
    scenarios: {
        manager_flow: {
            executor: 'per-vu-iterations',
            vus: 20,
            iterations: 1,
            maxDuration: '2m',
        },
    },
    thresholds: {
        http_req_failed: ['rate<0.05'],
        http_req_duration: ['p(95)<2500'],
    },
};

export default function () {
    const email = getManagerEmail(__VU);
    const token = login(email);
    if (!token) return;

    const params = authHeaders(token);

    const notifRes = http.get(`${BASE_URL}/api/notifications/unread`, params);
    check(notifRes, { 'manager notifications/unread 200': (r) => r.status === 200 });

    const pendingRes = http.get(`${BASE_URL}/api/applications/manager/pending`, params);
    check(pendingRes, {
        'GET /api/applications/manager/pending 200': (r) => r.status === 200,
    });

    if (pendingRes.status === 200) {
        const pendingList = pendingRes.json();
        if (Array.isArray(pendingList) && pendingList.length > 0) {
            const appId = pendingList[0].id;
            const patchPayload = JSON.stringify({
                newStatus: 'APPROVED',
                decisionReason: 'Akceptacja w tescie wydajnosciowym K6',
            });

            const patchRes = http.patch(
                `${BASE_URL}/api/applications/${appId}/status`,
                patchPayload,
                params
            );
            check(patchRes, {
                'PATCH /api/applications/{id}/status 200': (r) => r.status === 200,
            });
        }
    }

    sleep(0.1);
}
