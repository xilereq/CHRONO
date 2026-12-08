import http from 'k6/http';
import { check } from 'k6';

export const BASE_URL = __ENV.BASE_URL || 'https://backend:8443';
export const DEFAULT_PASSWORD = __ENV.TEST_PASSWORD || 'password123';

export function getUserEmail(vu) {
    const idx = ((vu - 1) % 200) + 1;
    return `testuser${idx}@chrono.pl`;
}

export function getManagerEmail(vu) {
    const idx = ((vu - 1) % 20) + 1;
    return `testuser${idx}@chrono.pl`;
}

export function getEmployeeEmail(vu) {
    const idx = ((vu - 1) % 180) + 21;
    return `testuser${idx}@chrono.pl`;
}

export function login(email, password = DEFAULT_PASSWORD) {
    const payload = JSON.stringify({ email, password });
    const params = {
        headers: { 'Content-Type': 'application/json' },
    };

    const res = http.post(`${BASE_URL}/api/auth/login`, payload, params);

    check(res, {
        'login status 200': (r) => r.status === 200,
        'login zwrocil token': (r) => {
            try {
                return !!r.json('token');
            } catch (_) {
                return false;
            }
        },
    });

    if (res.status !== 200) {
        return null;
    }
    return res.json('token');
}

export function authHeaders(token) {
    return {
        headers: {
            Authorization: `Bearer ${token}`,
            'Content-Type': 'application/json',
        },
    };
}
