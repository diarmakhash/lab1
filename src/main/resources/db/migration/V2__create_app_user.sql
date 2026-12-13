-- Registration: accounts people create on the sign-in page. Passwords are stored only as BCrypt hashes.
-- V1 is not touched. A new account can only be a REQUESTER: the APPROVER stays a dev account.
CREATE TABLE app_user (
  id             uuid PRIMARY KEY,
  username       text NOT NULL UNIQUE,
  password_hash  text NOT NULL,
  role           text NOT NULL,
  created_at     timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT app_user_role_known CHECK (role IN ('REQUESTER'))
);
