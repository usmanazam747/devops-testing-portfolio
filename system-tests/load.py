"""Short load check: tenants report and read repairs. Fails on any error or a slow 95th percentile.

It is a smoke alarm on a shared CI machine, not a capacity measurement."""

import os
import uuid

import requests
from locust import HttpUser, between, events, task

ACCOUNTS = os.getenv("ACCOUNTS_URL", "http://localhost:5000")
P95_LIMIT_MS = 500


class Tenant(HttpUser):
    host = os.getenv("REPAIRS_URL", "http://localhost:8080")
    wait_time = between(0.2, 0.8)

    def on_start(self):
        body = {"username": f"load-{uuid.uuid4().hex[:12]}", "password": uuid.uuid4().hex}
        requests.post(f"{ACCOUNTS}/api/users", json=body, timeout=30).raise_for_status()
        reply = requests.post(f"{ACCOUNTS}/api/login", json=body, timeout=30)
        self.client.headers["Authorization"] = f"Bearer {reply.json()['token']}"

    @task(1)
    def report(self):
        self.client.post("/api/repairs", json={"unit": "WE 01", "description": "Tap drips"})

    @task(4)
    def read(self):
        self.client.get("/api/repairs")


@events.quitting.add_listener
def judge(environment, **_):
    total = environment.stats.total
    p95 = total.get_response_time_percentile(0.95) or 0
    print(f"requests={total.num_requests} failures={total.num_failures} p95={p95:.0f}ms")
    if total.num_requests == 0 or total.num_failures or p95 > P95_LIMIT_MS:
        environment.process_exit_code = 1
