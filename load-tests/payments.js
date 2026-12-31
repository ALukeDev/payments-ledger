import { check } from 'k6';
import exec from 'k6/execution';
import http from 'k6/http';

const API = __ENV.API || 'http://localhost:8080/api';
const MAILPIT = __ENV.MAILPIT || 'http://localhost:8025';
const USERS = Number(__ENV.USERS || 50);
const RATE = Number(__ENV.RATE || 230);
const DURATION = __ENV.DURATION || '1m';
const PASSWORD = `load test ${uuid()}`;

const scenarios = {
  spread: { executor: 'constant-arrival-rate', rate: RATE, duration: DURATION, preAllocatedVUs: 200, maxVUs: 500 },
  busy: { executor: 'constant-arrival-rate', rate: RATE, duration: DURATION, preAllocatedVUs: 200, maxVUs: 500 },
  climb: {
    executor: 'ramping-arrival-rate',
    startRate: RATE,
    preAllocatedVUs: 200,
    maxVUs: 1000,
    stages: [2, 4, 6, 8].map((times) => ({ target: RATE * times, duration: '15s' })),
  },
};
const chosen = __ENV.SCENARIO || 'spread';

export const options = {
  scenarios: { [chosen]: scenarios[chosen] },
  setupTimeout: '3m',
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max'],
  thresholds: {
    'http_req_duration{name:pay}': ['p(99)<500'],
    'checks{name:pay}': ['rate>0.999'],
    dropped_iterations: ['count==0'],
  },
};

export function setup() {
  return Array.from({ length: USERS }, createFundedUser);
}

export default function (users) {
  const sender = users[1 + Math.floor(Math.random() * (users.length - 1))];
  const recipient = chosen === 'busy' ? users[0] : otherThan(sender, users);
  const response = http.post(
    `${API}/transfers`,
    JSON.stringify({ fromAccountId: sender.account, toAccountId: recipient.account, amount: 1, currency: 'GBP' }),
    { headers: { ...sender.headers, 'Idempotency-Key': uuid() }, tags: { name: 'pay' } },
  );
  check(response, { 'payment accepted': (r) => r.status === 201 }, { name: 'pay' });
}

function createFundedUser() {
  const email = `load-${uuid()}@example.com`;
  const json = { 'Content-Type': 'application/json' };
  expect(http.post(`${API}/registrations`, JSON.stringify({ email }), { headers: json }), 202);
  const token = tokenSentTo(email);
  expect(
    http.post(`${API}/registrations/complete`, JSON.stringify({ token, name: 'Load test', password: PASSWORD }), {
      headers: json,
    }),
    201,
  );

  http.cookieJar().clear(API);
  const login = http.post(`${API}/sessions`, JSON.stringify({ email, password: PASSWORD }), { headers: json });
  expect(login, 204);
  const session = login.headers['Set-Cookie'].match(/__Host-session=([^;]+)/)[1];
  const csrf = uuid();
  const headers = { ...json, Cookie: `__Host-session=${session}; XSRF-TOKEN=${csrf}`, 'X-XSRF-TOKEN': csrf };

  const opened = http.post(`${API}/accounts`, JSON.stringify({ type: 'current' }), { headers });
  expect(opened, 201);
  const account = opened.json('id');
  expect(
    http.post(`${API}/accounts/${account}/test-deposits`, JSON.stringify({ amount: 1000000 }), { headers }),
    200,
  );
  return { account, headers };
}

function tokenSentTo(email) {
  for (let attempt = 0; attempt < 100; attempt++) {
    const found = http.get(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(`to:"${email}"`)}`).json('messages');
    if (found.length > 0) {
      return http.get(`${MAILPIT}/api/v1/message/${found[0].ID}`).json('Text').match(/#token=(\S+)/)[1];
    }
  }
  return exec.test.abort(`No email reached ${email}`);
}

function expect(response, status) {
  if (response.status !== status) {
    exec.test.abort(`${response.request.method} ${response.url} returned ${response.status}, not ${status}`);
  }
}

function otherThan(sender, users) {
  const other = users[Math.floor(Math.random() * users.length)];
  return other.account === sender.account ? otherThan(sender, users) : other;
}

function uuid() {
  return 'xxxxxxxx-xxxx-4xxx-8xxx-xxxxxxxxxxxx'.replace(/x/g, () => Math.floor(Math.random() * 16).toString(16));
}
