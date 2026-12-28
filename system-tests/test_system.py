"""Tests against the two running services: accounts issues the token, repairs has to accept it."""

import os
import uuid

import pytest
import requests

ACCOUNTS = os.getenv("ACCOUNTS_URL", "http://localhost:5000")
REPAIRS = os.getenv("REPAIRS_URL", "http://localhost:8080")
PASSWORD = os.environ["DEMO_PASSWORD"]


def login(username):
    body = {"username": username, "password": PASSWORD}
    reply = requests.post(f"{ACCOUNTS}/api/login", json=body, timeout=10)
    assert reply.status_code == 200, reply.text
    session = requests.Session()
    session.headers["Authorization"] = f"Bearer {reply.json()['token']}"
    return session


@pytest.fixture
def tenant():
    name = f"tenant-{uuid.uuid4().hex[:10]}"
    body = {"username": name, "password": PASSWORD}
    assert requests.post(f"{ACCOUNTS}/api/users", json=body, timeout=10).status_code == 201
    return login(name)


def post(session, path="", body=None):
    return session.post(f"{REPAIRS}/api/repairs{path}", json=body, timeout=10)


def test_expensive_repair_from_report_to_done(tenant):
    manager, owner = login("demo-manager"), login("demo-owner")
    order = post(tenant, body={"unit": "WE 04", "description": "Heating is cold"}).json()
    path = f"/{order['id']}"
    quote = {"contractor": "Demo GmbH", "amount": "2400.00"}
    assert post(tenant, path + "/quote", quote).status_code == 403
    assert post(manager, path + "/quote", quote).status_code == 200
    assert post(manager, path + "/approve").status_code == 403  # above 1,000 EUR
    assert post(owner, path + "/approve").json()["approvedBy"] == "demo-owner"
    assert post(manager, path + "/complete").json()["status"] == "DONE"


def test_token_changed_by_hand_is_refused(tenant):
    head, payload, signature = tenant.headers["Authorization"].split(".")
    flipped = ("A" if signature[0] != "A" else "B") + signature[1:]
    tenant.headers["Authorization"] = f"{head}.{payload}.{flipped}"
    assert tenant.get(f"{REPAIRS}/api/repairs", timeout=10).status_code == 401
    assert tenant.get(f"{ACCOUNTS}/api/users/me", timeout=10).status_code == 401
