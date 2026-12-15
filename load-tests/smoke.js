import http from 'k6/http';
import { check } from 'k6';

export const options = {
    vus: 1,
    duration: '5s',
};

// k6 chama essa função em loop até acabar a duration, cada execução é interação.
export default function () {
    const res = http.get('http://localhost:8080/orders/00000000-0000-0000-0000-000000000000');

    check(res, {
        'is 404': (r) => r.status === 404,
    });
}