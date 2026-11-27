# DevOps & Testing Portfolio: E-Commerce Microservices

[![CI/CD Pipeline](https://github.com/usmanazam747/devops-testing-portfolio/actions/workflows/ci-cd-enhanced.yml/badge.svg)](https://github.com/usmanazam747/devops-testing-portfolio/actions/workflows/ci-cd-enhanced.yml)

A small e-commerce backend used to practise CI/CD and test automation end to end: two services in different languages, each tested at several levels and built into Docker images by a GitHub Actions pipeline.

## What is in the repo

| Part | Stack | Status |
|---|---|---|
| `services/user-service` | Python, Flask, PostgreSQL, Redis | Implemented, unit + integration + load tested |
| `services/product-service` | Java 17, Spring Boot, Maven | Implemented, unit tested (JUnit, JaCoCo coverage) |
| `tests/unit` | pytest | Runs in CI with coverage |
| `tests/integration` | pytest + requests against the running user service | Runs in CI |
| `tests/performance` | Locust (50 users, 2 min) | Runs in CI, HTML/CSV report as artifact |
| `tests/e2e`, `tests/robot-framework` | Selenium, Robot Framework | Drafted; disabled in CI until a frontend exists |
| `.github/workflows/ci-cd-enhanced.yml` | GitHub Actions | Main pipeline |
| `.gitlab-ci.yml` | GitLab CI | Alternative pipeline definition |

## CI/CD pipeline (GitHub Actions)

1. **Code quality and security:** Pylint, Flake8, Black, Bandit, Safety
2. **Python unit tests** with Postgres and Redis service containers, coverage report
3. **Java unit tests** with Maven and JaCoCo coverage
4. **Integration tests** against the running user service, after a health check
5. **Docker images** for both services, built with Buildx and pushed to GitHub Container Registry
6. **Performance tests** with Locust against the user service
7. **Deploy staging / production:** placeholder jobs (environments and gates defined, no target yet)

## Run locally

```bash
docker compose up -d postgres redis user-service product-service
./ci-cd/scripts/run-all-tests.sh
```

- User API: http://localhost:5000 (health: `/health`)
- Product API: http://localhost:8080 (health: `/actuator/health`)

## Docs

See [`docs/`](docs/) for getting started, environment setup and the API documentation.

## Next steps

- Order service (Node.js) and a React frontend, then enable the E2E and Robot Framework suites
- Real staging deployment target behind the existing environment gates

## Contact

Muhammad Usman · [LinkedIn](https://www.linkedin.com/in/usmanazam74) · [GitHub](https://github.com/usmanazam747)
