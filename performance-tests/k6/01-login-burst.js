import { sleep } from 'k6';
import { getUserEmail, login } from './lib.js';

export const options = {
    insecureSkipTLSVerify: true,
    scenarios: {
        login_burst: {
            executor: 'per-vu-iterations',
            vus: 200,
            iterations: 1,
            maxDuration: '2m',
        },
    },
    thresholds: {
        http_req_failed: ['rate<0.05'],
        http_req_duration: ['p(95)<5000'],
    },
};

export default function () {
    const email = getUserEmail(__VU);
    login(email);
    sleep(0.1);
}
