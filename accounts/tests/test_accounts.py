from datetime import UTC, datetime, timedelta

import jwt
import pytest
from app import add_user, create_app, db

SECRET = "unit-test-secret-with-32-characters!"
PASSWORD = "correct-horse-battery"


@pytest.fixture
def app():
    app = create_app("sqlite://", SECRET)
    with app.app_context():
        db.create_all()
        yield app


@pytest.fixture
def client(app):
    return app.test_client()


def body(username="lena", password=PASSWORD, **more):
    return {"json": {"username": username, "password": password, **more}}


def bearer(client, username="lena"):
    token = client.post("/api/login", **body(username)).json["token"]
    return {"headers": {"Authorization": f"Bearer {token}"}}


def test_health(client):
    assert client.get("/health").status_code == 200


def test_register_login_and_read_own_account(client):
    created = client.post("/api/users", **body())
    assert (created.status_code, created.json["role"]) == (201, "tenant")
    assert "password" not in str(created.json)
    assert client.get("/api/users/me", **bearer(client)).json["username"] == "lena"


def test_nobody_can_register_as_manager(client):
    assert client.post("/api/users", **body(role="manager")).json["role"] == "tenant"


def test_duplicate_username_is_refused(client):
    client.post("/api/users", **body())
    assert client.post("/api/users", **body()).status_code == 409


@pytest.mark.parametrize(
    "data", [None, [], {}, {"username": "x"}, {"username": 1, "password": PASSWORD}, "text"]
)
@pytest.mark.parametrize("path", ["/api/users", "/api/login"])
def test_bad_input_is_400_not_500(client, path, data):
    assert client.post(path, json=data).status_code == 400


def test_short_password_is_refused(client):
    assert client.post("/api/users", **body(password="short")).status_code == 400


def test_wrong_password_and_unknown_user_look_the_same(client):
    client.post("/api/users", **body())
    wrong = client.post("/api/login", **body(password="wrong-password-123"))
    unknown = client.post("/api/login", **body(username="nobody"))
    assert (
        (wrong.status_code, wrong.json) == (unknown.status_code, unknown.json) == (401, wrong.json)
    )


def test_tenant_cannot_list_users_but_manager_can(client):
    client.post("/api/users", **body())
    add_user("max", PASSWORD, "manager")
    assert client.get("/api/users", **bearer(client)).status_code == 403
    assert len(client.get("/api/users", **bearer(client, "max")).json) == 2


@pytest.mark.parametrize("change", [{"exp": datetime.now(UTC) - timedelta(1)}, {"iss": "other"}])
def test_expired_or_foreign_token_is_refused(client, change):
    client.post("/api/users", **body())
    claims = {"iss": "accounts", "sub": "lena", "exp": datetime.now(UTC) + timedelta(1), **change}
    token = jwt.encode(claims, SECRET, algorithm="HS256")
    result = client.get("/api/users/me", headers={"Authorization": f"Bearer {token}"})
    assert result.status_code == 401


def test_missing_token_is_refused(client):
    assert client.get("/api/users/me").status_code == 401


def test_weak_secret_stops_the_start():
    with pytest.raises(ValueError):
        create_app("sqlite://", "too-short")


def test_init_db_adds_demo_staff_once(app, monkeypatch, client):
    monkeypatch.setenv("DEMO_PASSWORD", PASSWORD)
    for _ in range(2):
        assert app.test_cli_runner().invoke(args=["init-db"]).exit_code == 0
    names = [u["username"] for u in client.get("/api/users", **bearer(client, "demo-owner")).json]
    assert names == ["demo-manager", "demo-owner"]
