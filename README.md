# Repair orders for property management: a tested delivery pipeline

[![CI](https://github.com/usmanazam747/devops-testing-portfolio/actions/workflows/ci.yml/badge.svg)](https://github.com/usmanazam747/devops-testing-portfolio/actions/workflows/ci.yml)

Two small services in two languages, and a pipeline that publishes only what it has tested as a whole. The scenario: a tenant reports a repair, the property manager gets a quote, and expensive orders need the owner's approval. All data is invented.

```mermaid
flowchart LR
  A[Accounts, Python<br/>lint, security rules,<br/>vulnerability scan, tests] --> S
  B[Repairs, Java<br/>tests, coverage gate] --> S
  S[Build both images<br/>start with Postgres] --> T[System tests] --> L[Load check] --> P[Publish the same images<br/>main only]
```

Every step blocks the next one. Nothing is allowed to fail quietly.

## The services

| Service | Stack | Job |
|---|---|---|
| `accounts` | Python, Flask, SQLAlchemy | Registration, login, signed tokens with a role |
| `repairs` | Java 17, Spring Boot, Spring Security | Repair orders and their approval rules |

An order moves only forward: `REPORTED` → `QUOTED` → `APPROVED` → `DONE`.

| | Tenant | Manager | Owner |
|---|---|---|---|
| Report a repair | yes | yes | yes |
| See orders | own only | all | all |
| Enter a quote, mark as done | no | yes | no |
| Approve up to 1,000 EUR | no | yes | yes |
| Approve above 1,000 EUR | no | no | yes |

## Decisions

- **Test the images, then publish those images.** The system job builds once. The published image is the one that passed, not a second build.
- **Locked Python dependencies with hashes.** An earlier version of this repo broke without a code change: SQLAlchemy was not pinned, a new release switched its default Postgres driver, and the tests could no longer start.
- **No default secrets.** A missing or short `JWT_SECRET` stops the accounts service at start. CI creates new random secrets for each run.
- **Someone else's order returns 404, not 403**, so the answer does not reveal that it exists.
- **The approval limit lives in the order itself** (`Repair.java`), not in the web layer, so no future endpoint can skip it.
- **The load check is a smoke alarm**: 20 users for 30 seconds, no errors allowed, 95th percentile under 500 ms. It does not measure capacity.

## Run it

Needs Docker.

```bash
cp .env.example .env   # then put your own values in it
docker compose up --build --wait
```

Accounts: http://localhost:5000, repairs: http://localhost:8080. The demo staff users are `demo-manager` and `demo-owner`, with the `DEMO_PASSWORD` you set.

Tests for each part:

```bash
pip install --require-hashes -r accounts/requirements-dev.txt
pytest                                  # accounts
(cd repairs && mvn verify)              # repairs
set -a; . ./.env; set +a
pytest system-tests/test_system.py      # needs the running system
```

## Limits

- The pipeline ends at the image registry. There is no hosted environment, so there is no deploy step.
- Both services share one token secret. With more services, a key pair is better, so only `accounts` can sign.
- A role change takes effect in `repairs` when the token expires, after one hour at most.
- Only the Python dependencies are scanned for known vulnerabilities, not the Java ones or the base images.
- Tables are created by the services at start. A real system needs versioned migrations.
