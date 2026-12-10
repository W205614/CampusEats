import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { resolve } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';

const alertname = 'CampusEatsRefundFailures';

if (process.argv[2] === '--fixture') {
  // Runs only inside the isolated Docker network created below.
  let failedRefunds = 0;
  const events = [];
  createServer(async (req, res) => {
    if (req.method === 'POST' && req.url === '/notifications') {
      let body = '';
      for await (const chunk of req) body += chunk;
      const message = JSON.parse(body);
      for (const alert of message.alerts) {
        if (alert.labels.alertname === alertname) {
          events.push({ status: alert.status, alertname, receivedAt: new Date().toISOString() });
        }
      }
      res.writeHead(204).end();
    } else if (req.method === 'POST' && req.url === '/failure') {
      failedRefunds = 1;
      res.writeHead(204).end();
    } else if (req.method === 'POST' && req.url === '/recovery') {
      failedRefunds = 0;
      res.writeHead(204).end();
    } else if (req.url === '/metrics') {
      res.writeHead(200, { 'Content-Type': 'text/plain; version=0.0.4' }).end(
        `campus_metrics_valid 1\ncampus_refund_failed ${failedRefunds}\n` +
        `campus_backup_last_verified_timestamp_seconds ${Math.floor(Date.now() / 1000)}\n`,
      );
    } else if (req.url === '/events') {
      res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify(events));
    } else {
      res.writeHead(404).end();
    }
  }).listen(8080);
} else {
  const suffix = 'campuseats-monitor-test-' + randomUUID().slice(0, 8);
  const directory = resolve('.local/stability-closeout', suffix);
  const rules = resolve('deploy/production/monitoring/alerts.yml');
  const production = readFileSync('compose.production.yaml', 'utf8');
  const prom = /\$\{PROMETHEUS_IMAGE:-([^}]+)\}/.exec(production)[1];
  const alertmanager = /\$\{ALERTMANAGER_IMAGE:-([^}]+)\}/.exec(production)[1];
  const node = /^FROM (node:[^ ]+) AS build/.exec(readFileSync('deploy/web.Dockerfile', 'utf8'))[1];
  const containers = [];
  const docker = (...args) =>
    execFileSync('docker', args, { encoding: 'utf8', timeout: 180_000 }).trim();
  const mount = (from, to) => ['--mount', `type=bind,src=${from},dst=${to},readonly`];

  mkdirSync(directory, { recursive: true });
  writeFileSync(resolve(directory, 'prometheus.yml'),
    'global: { scrape_interval: 5s, evaluation_interval: 5s }\n' +
    'rule_files: [/rules.yml]\nalerting:\n  alertmanagers:\n' +
    '    - static_configs: [{ targets: ["alertmanager:9093"] }]\n' +
    'scrape_configs:\n  - job_name: campuseats\n' +
    '    static_configs: [{ targets: ["fixture:8080"] }]\n');
  writeFileSync(resolve(directory, 'alertmanager.yml'),
    'route: { receiver: fixture, group_by: [alertname], group_wait: 1s, group_interval: 5s }\n' +
    'receivers:\n  - name: fixture\n    webhook_configs:\n' +
    '      - { url: "http://fixture:8080/notifications", send_resolved: true }\n');

  function run(alias, options, image, ...command) {
    const id = docker('run', '--rm', '-d', '--name', `${suffix}-${alias}`,
      '--network', suffix, '--network-alias', alias, ...options, image, ...command);
    containers.push(id);
    return id;
  }

  function query(id, path, method = 'GET') {
    return docker('exec', id, 'node', '-e',
      `const r = await fetch('http://127.0.0.1:8080'+process.argv[1], {
        method: process.argv[2], signal: AbortSignal.timeout(3000)
      }); if (!r.ok) throw Error(r.status); console.log(await r.text());`,
      path, method);
  }

  async function observe(id, status) {
    const until = Date.now() + 110_000;
    do {
      const events = JSON.parse(query(id, '/events'));
      if (events.some((event) => event.status === status)) return events;
      await delay(2_000);
    } while (Date.now() < until);
    throw new Error(`Webhook did not receive ${alertname} ${status}`);
  }

  docker('network', 'create', '--internal', suffix);
  try {
    const fixture = run('fixture', mount(resolve('scripts/tests/verify-monitoring-delivery.mjs'), '/fixture.mjs'),
      node, 'node', '/fixture.mjs', '--fixture');
    run('alertmanager', mount(resolve(directory, 'alertmanager.yml'), '/fixture-alertmanager.yml'),
      alertmanager, '--config.file=/fixture-alertmanager.yml');
    run('prometheus', [...mount(resolve(directory, 'prometheus.yml'), '/fixture-prometheus.yml'), ...mount(rules, '/rules.yml')],
      prom, '--config.file=/fixture-prometheus.yml');
    query(fixture, '/failure', 'POST');
    await observe(fixture, 'firing');
    query(fixture, '/recovery', 'POST');
    const events = await observe(fixture, 'resolved');
    writeFileSync(resolve(directory, 'notifications.json'), JSON.stringify(events, null, 2) + '\n');
    console.log(JSON.stringify({ result: 'PASSED', events, directory }));
  } catch (error) {
    for (const id of containers) {
      writeFileSync(resolve(directory, `${id.slice(0, 12)}.log`), docker('logs', id));
    }
    throw error;
  } finally {
    if (containers.length) docker('stop', '--time', '5', ...containers);
    docker('network', 'rm', suffix);
  }
}
