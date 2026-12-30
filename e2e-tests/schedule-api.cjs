// Run only on an isolated Main with non-empty user and group lists.
// Schedule deletion leaves history and CSV files in the test instance.
// Requires Node.js, playwright, Edge (or LAB_BROWSER), LAB_USERNAME and LAB_PASSWORD.
// node e2e-tests/schedule-api.cjs <ad|ipa|ol> <reader|operator|admin> <Main loopback port>
// Operator and admin need the ADMIN application role. Run each role separately.
const assert = require('node:assert/strict');
const { chromium } = require('playwright');

const [provider, role, port] = process.argv.slice(2);
assert(['ad', 'ipa', 'ol'].includes(provider));
assert(['reader', 'operator', 'admin'].includes(role));
assert(/^\d{1,5}$/.test(port) && +port > 0 && +port <= 65535);
assert(process.env.LAB_USERNAME && process.env.LAB_PASSWORD, 'Missing lab credentials');

const origin = 'http://127.0.0.1:' + port;
const base = origin + '/api/reports/schedules';

async function verify(page) {
    async function request(method, path, expected, headers = {}, data) {
        const response = await page.request.fetch(base + path, {
            method, headers, data, maxRedirects: 0, timeout: 90000
        });
        assert.equal(response.status(), expected, method + ' ' + path + ' returned ' + response.status());
        return response;
    }

    await request('GET', '', 401);
    await page.goto(origin + '/management/users', { timeout: 60000 });
    assert.equal(new URL(page.url()).origin, origin);
    await page.locator('input[name=username]').fill(process.env.LAB_USERNAME);
    await page.locator('input[name=password]').fill(process.env.LAB_PASSWORD);
    await page.getByRole('button', { name: 'Log in', exact: true }).click();
    await page.waitForURL(url => url.origin === origin && url.pathname !== '/login', { timeout: 45000 });

    if (provider !== 'ad') {
        await page.goto(origin + '/management/groups');
        await page.getByRole('button', { name: 'Group membership', exact: true }).click();
        const download = page.locator('a[download][href$="group-membership.csv"]').last();
        await download.waitFor();
        const csv = await (await page.request.get(await download.evaluate(link => link.href))).text();
        assert(csv.includes('Group DN') && csv.includes('DIRECT') && csv.includes('EFFECTIVE'));
    }

    if (role === 'reader') {
        for (const path of ['', '/csrf', '/runs', '/files/test.csv']) {
            await request('GET', path, 403);
        }
        const id = '/00000000-0000-0000-0000-000000000000';
        for (const [method, path] of [['POST', ''], ['PUT', id], ['DELETE', id], ['POST', id + '/runs']]) {
            await request(method, path, 403);
        }
        return;
    }

    const { header, token } = await (await request('GET', '/csrf', 200)).json();
    const headers = { [header]: token };
    const schedules = async () => (await request('GET', '', 200)).json();
    const initial = await schedules();
    const reports = provider === 'ad' ? ['users', 'groups'] : ['users', 'groups', 'membership'];
    for (const kind of reports) {
        const entry = kind === 'membership' ? 'groups' : kind;
        const data = {
            name: 'Lab-' + role + '-' + kind, entry,
            reportId: provider === 'ad' ? entry : kind === 'membership' ? kind : 'catalog',
            format: 'CSV', frequency: 'DAILY', hour: 4, minute: 12, timeZone: 'UTC',
            enabled: false, recipients: ''
        };
        await request('POST', '', 403, {}, data);
        const created = await (await request('POST', '', 201, headers, data)).json();
        const path = '/' + created.id;
        try {
            const read = async () => (await request('GET', path, 200)).json();
            assert.equal((await read()).name, data.name);
            await request('PUT', path, 200, headers, { ...data, minute: 25 });
            assert.equal((await read()).minute, 25);
            const run = await (await request('POST', path + '/runs', 200, headers)).json();
            assert.equal(run.status, 'COMPLETED');
            assert(!Object.hasOwn(run, 'filePath'));
            const history = await (await request('GET', '/runs', 200)).json();
            assert(history.some(item => item.file === run.file && item.configId === created.id));
            const csv = await (await request('GET', '/files/' + encodeURIComponent(run.file), 200)).text();
            if (kind === 'membership') {
                assert(csv.includes('Group DN') && csv.includes('DIRECT') && csv.includes('EFFECTIVE'));
            }
            assert(csv.trim().split('\n').length > 1, 'Expected a non-empty lab catalog');
        } finally {
            await request('DELETE', path, 204, headers);
        }
        await request('GET', path, 404);
    }
    assert.deepEqual(await schedules(), initial);
}

(async () => {
    const browser = await chromium.launch({ channel: process.env.LAB_BROWSER || 'msedge' });
    try {
        await verify(await browser.newPage({ locale: 'en-US' }));
        console.log(provider, role, 'PASS');
    } finally {
        await browser.close();
    }
})().catch(error => {
    console.error(error.message);
    process.exitCode = 1;
});
