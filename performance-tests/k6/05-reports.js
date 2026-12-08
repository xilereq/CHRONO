import http from 'k6/http';
import { check, sleep } from 'k6';
import { BASE_URL, getManagerEmail, login, authHeaders } from './lib.js';

export const options = {
    insecureSkipTLSVerify: true,
    scenarios: {
        reports_generation: {
            executor: 'per-vu-iterations',
            vus: 20,
            iterations: 1,
            maxDuration: '3m',
        },
    },
    thresholds: {
        http_req_failed: ['rate<0.05'],
        http_req_duration: ['p(95)<5000'],
    },
};

const START_DATE = '2026-01-01';
const END_DATE = '2026-01-31';
const FORMATS = ['CSV', 'XLSX', 'PDF'];

export default function () {
    // Konta menedżerów posiadają dostęp zarówno do /timesheet/me jak i /workload/team
    const email = getManagerEmail(__VU);
    const token = login(email);
    if (!token) return;

    const params = authHeaders(token);

    for (const fmt of FORMATS) {
        const tsRes = http.get(
            `${BASE_URL}/api/reports/timesheet/me?startDate=${START_DATE}&endDate=${END_DATE}&format=${fmt}`,
            params
        );
        check(tsRes, {
            [`timesheet/me (${fmt}) 200`]: (r) => r.status === 200 && r.body.length > 0,
        });

        const wlRes = http.get(
            `${BASE_URL}/api/reports/workload/team?startDate=${START_DATE}&endDate=${END_DATE}&format=${fmt}`,
            params
        );
        check(wlRes, {
            [`workload/team (${fmt}) 200`]: (r) => r.status === 200 && r.body.length > 0,
        });

        sleep(0.1);
    }
}
