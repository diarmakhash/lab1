# Changelog

## Rating 2
- REST: POST, GET, 201, 400, 404, 409
- Security: login, two roles (REQUESTER, APPROVER), 401, 403
- Config: dev and prod, health and info
- Integration: budget check before approve, timeout 503 DOWNSTREAM, 4xx 422 DOWNSTREAM_REJECTED, correlation id, one log line
- Delivery: Dockerfile, Actions verify, local health 200
- Frozen: bug fixes only until the defense

## Delivery to the server
- CD: `deploy` job in `ci.yml` (needs `verify`, push to `main` only, Render deploy hook in a GitHub secret)
- Demo budget stub (off by default) so approve works on the public host
- README: architecture, public URLs, environment variable names


## Registration (requested by the lecturer)
- Create account on the sign-in page: `POST /api/v1/auth/register`, table `app_user` (Flyway V2), BCrypt hashes
- Every new account is a REQUESTER; APPROVER stays a dev account
- New tests: RegisterControllerTest, AccountServiceTest, RegistrationApiIntegrationTest
