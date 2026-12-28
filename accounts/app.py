"""Accounts service: registration, login and signed tokens that carry the user's role."""

import os
from datetime import UTC, datetime, timedelta
from functools import wraps

import jwt
from flask import Flask, g, jsonify, request
from flask_sqlalchemy import SQLAlchemy
from sqlalchemy.exc import IntegrityError
from werkzeug.security import check_password_hash, generate_password_hash

ROLES = ("tenant", "manager", "owner")
db = SQLAlchemy()


class User(db.Model):
    __tablename__ = "users"

    id = db.Column(db.Integer, primary_key=True)
    username = db.Column(db.String(80), unique=True, nullable=False)
    password_hash = db.Column(db.String(255), nullable=False)
    role = db.Column(db.String(20), nullable=False, default="tenant")

    def to_dict(self):
        return {"id": self.id, "username": self.username, "role": self.role}


def add_user(username, password, role="tenant"):
    user = User(username=username, password_hash=generate_password_hash(password), role=role)
    db.session.add(user)
    db.session.commit()
    return user


def create_app(database_url=None, secret=None):
    app = Flask(__name__)
    app.config["SQLALCHEMY_DATABASE_URI"] = database_url or os.environ["DATABASE_URL"]
    secret = secret or os.environ["JWT_SECRET"]  # no default: a missing secret must stop the start
    if len(secret) < 32:
        raise ValueError("JWT_SECRET must have at least 32 characters")
    db.init_app(app)

    def error(status, message):
        return jsonify(error=message), status

    def credentials():
        """Username and password from the request body, or None if either is unusable."""
        data = request.get_json(silent=True)
        if not isinstance(data, dict):
            return None
        name, password = data.get("username"), data.get("password")
        if not isinstance(name, str) or not isinstance(password, str):
            return None
        return (name.strip(), password) if name.strip() and password else None

    def requires(*roles):
        def wrap(view):
            @wraps(view)
            def inner(*args, **kwargs):
                scheme, _, token = request.headers.get("Authorization", "").partition(" ")
                try:
                    claims = jwt.decode(
                        token,
                        secret,
                        algorithms=["HS256"],
                        issuer="accounts",
                        options={"require": ["exp", "sub"]},
                    )
                except jwt.InvalidTokenError:
                    return error(401, "missing or invalid token")
                g.user = db.session.scalar(db.select(User).filter_by(username=claims["sub"]))
                if scheme != "Bearer" or g.user is None:
                    return error(401, "missing or invalid token")
                if roles and g.user.role not in roles:
                    return error(403, "not allowed for your role")
                return view(*args, **kwargs)

            return inner

        return wrap

    @app.get("/health")
    def health():
        db.session.execute(db.text("select 1"))
        return jsonify(status="ok")

    @app.post("/api/users")
    def register():
        given = credentials()
        if not given:
            return error(400, "username and password are required")
        username, password = given
        if len(username) > 80 or len(password) < 12:
            return error(400, "username: at most 80 characters, password: at least 12")
        try:
            user = add_user(username, password)  # always a tenant, whatever the request says
        except IntegrityError:
            db.session.rollback()
            return error(409, "username already exists")
        return jsonify(user.to_dict()), 201

    @app.post("/api/login")
    def login():
        given = credentials()
        if not given:
            return error(400, "username and password are required")
        user = db.session.scalar(db.select(User).filter_by(username=given[0]))
        if user is None or not check_password_hash(user.password_hash, given[1]):
            return error(401, "wrong username or password")
        now = datetime.now(UTC)
        claims = {
            "iss": "accounts",
            "sub": user.username,
            "role": user.role,
            "iat": now,
            "exp": now + timedelta(hours=1),
        }
        return jsonify(token=jwt.encode(claims, secret, algorithm="HS256"))

    @app.get("/api/users/me")
    @requires()
    def me():
        return jsonify(g.user.to_dict())

    @app.get("/api/users")
    @requires("manager", "owner")
    def list_users():
        return jsonify([u.to_dict() for u in db.session.scalars(db.select(User).order_by(User.id))])

    @app.cli.command("init-db")
    def init_db():
        """Create the tables, plus demo staff accounts if DEMO_PASSWORD is set."""
        db.create_all()
        if password := os.getenv("DEMO_PASSWORD"):
            for role in ("manager", "owner"):
                if not db.session.scalar(db.select(User).filter_by(username=f"demo-{role}")):
                    add_user(f"demo-{role}", password, role)

    return app
