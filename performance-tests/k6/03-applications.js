import http from 'k6/http';
import { check, sleep } from 'k6';
import { BASE_URL, getEmployeeEmail, login, authHeaders } from './lib.js';

export const options = {
    insecureSkipTLSVerify: true,
    scenarios: {
        employee_applications: {
            executor: 'per-vu-iterations',
            vus: 50,
            iterations: 1,
            maxDuration: '2m',
        },
    },
    thresholds: {
        http_req_failed: ['rate<0.05'],
        http_req_duration: ['p(95)<2500'],
    },
};

function getWorkingDateForVu(vu) {
    const weekOffset = Math.floor((vu - 1) / 5) * 7;
    const dayOffset = (vu - 1) % 5;
    const baseDate = new Date(Date.UTC(2027, 2, 1));
    baseDate.setUTCDate(baseDate.getUTCDate() + weekOffset + dayOffset);
    return baseDate.toISOString().split('T')[0];
}

export default function () {
    const email = getEmployeeEmail(__VU);
    const token = login(email);
    if (!token) return;

    const params = authHeaders(token);
    const dateStr = getWorkingDateForVu(__VU);

    const createPayload = JSON.stringify({
        type: 'HOME_OFFICE',
        startDate: dateStr,
        endDate: dateStr,
        reason: `Praca zdalna - test K6 (VU ${__VU})`,
        durationSeconds: 28800,
    });

    const createRes = http.post(`${BASE_URL}/api/applications/employee`, createPayload, params);
    check(createRes, {
        'POST /api/applications/employee 201': (r) => r.status === 201,
    });

    sleep(0.1);

    const myRes = http.get(`${BASE_URL}/api/applications/my`, params);
    check(myRes, {
        'GET /api/applications/my 200': (r) => r.status === 200,
    });
}
