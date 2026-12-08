import http from 'k6/http';
import { check, sleep } from 'k6';
import { BASE_URL, getEmployeeEmail, login, authHeaders } from './lib.js';

export const options = {
    insecureSkipTLSVerify: true,
    scenarios: {
        employee_day: {
            executor: 'per-vu-iterations',
            vus: 50,
            iterations: 1,
            maxDuration: '3m',
        },
    },
    thresholds: {
        http_req_failed: ['rate<0.05'],
        http_req_duration: ['p(95)<2500'],
    },
};

export default function () {
    const email = getEmployeeEmail(__VU);
    // Logowanie automatycznie uruchamia czas pracy przez UserLoginEvent w WorkLogService
    const token = login(email);
    if (!token) return;

    const params = authHeaders(token);

    const notifRes = http.get(`${BASE_URL}/api/notifications/unread`, params);
    check(notifRes, { 'notifications/unread 200': (r) => r.status === 200 });

    const statusRes = http.get(`${BASE_URL}/api/work-log/status`, params);
    check(statusRes, { 'work-log/status 200': (r) => r.status === 200 });

    const targetRes = http.get(`${BASE_URL}/api/work-log/today-target`, params);
    check(targetRes, { 'work-log/today-target 200': (r) => r.status === 200 });

    const statsRes = http.get(`${BASE_URL}/api/work-log/monthly-stats`, params);
    check(statsRes, { 'work-log/monthly-stats 200': (r) => r.status === 200 });

    const activeRes = http.get(`${BASE_URL}/api/work-log/active-time`, params);
    check(activeRes, { 'work-log/active-time 200': (r) => r.status === 200 });

    const cancelRes = http.post(`${BASE_URL}/api/work-log/cancel`, null, params);
    check(cancelRes, { 'work-log/cancel 200': (r) => r.status === 200 });

    sleep(0.1);

    const startRes = http.post(
        `${BASE_URL}/api/work-log/start`,
        JSON.stringify({ locationType: 'OFFICE' }),
        params
    );
    check(startRes, { 'work-log/start 201': (r) => r.status === 201 });

    sleep(0.1);

    const endRes = http.post(`${BASE_URL}/api/work-log/end`, null, params);
    check(endRes, { 'work-log/end 200': (r) => r.status === 200 });
}
