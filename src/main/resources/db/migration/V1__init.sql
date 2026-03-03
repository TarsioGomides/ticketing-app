CREATE TABLE tenants (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(255) NOT NULL,
    subdomain   VARCHAR(100) NOT NULL UNIQUE,
    settings    JSONB        NOT NULL DEFAULT '{}',
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE TABLE users (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL REFERENCES tenants(id),
    name                VARCHAR(255) NOT NULL,
    email               VARCHAR(255) NOT NULL,
    password_hash       VARCHAR(255) NOT NULL,
    phone               VARCHAR(20),
    cpf                 VARCHAR(14),
    role                VARCHAR(30)  NOT NULL,
    active              BOOLEAN      NOT NULL DEFAULT TRUE,
    first_access        BOOLEAN      NOT NULL DEFAULT TRUE,
    deleted             BOOLEAN      NOT NULL DEFAULT FALSE,
    deleted_at          TIMESTAMP,
    password_reset_token        VARCHAR(255),
    password_reset_token_expiry TIMESTAMP,
    created_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, email),
    UNIQUE (tenant_id, cpf)
);

CREATE INDEX idx_users_tenant_id    ON users(tenant_id);
CREATE INDEX idx_users_email        ON users(email);
CREATE INDEX idx_users_role         ON users(role);
CREATE INDEX idx_users_active       ON users(active);

CREATE TABLE categories (
    id          BIGSERIAL PRIMARY KEY,
    tenant_id   BIGINT       NOT NULL REFERENCES tenants(id),
    name        VARCHAR(255) NOT NULL,
    description TEXT,
    sla_hours   INTEGER      NOT NULL DEFAULT 24,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_categories_tenant_id ON categories(tenant_id);

CREATE TABLE tickets (
    id                  BIGSERIAL PRIMARY KEY,
    tenant_id           BIGINT       NOT NULL REFERENCES tenants(id),
    title               VARCHAR(500) NOT NULL,
    description         TEXT         NOT NULL,
    status              VARCHAR(30)  NOT NULL DEFAULT 'OPEN',
    priority            VARCHAR(20)  NOT NULL DEFAULT 'MEDIUM',
    category_id         BIGINT       REFERENCES categories(id),
    customer_id         BIGINT       NOT NULL REFERENCES users(id),
    agent_id            BIGINT       REFERENCES users(id),
    processing_status   VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    sla_deadline        TIMESTAMP,
    resolved_at         TIMESTAMP,
    closed_at           TIMESTAMP,
    created_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_tickets_tenant_id   ON tickets(tenant_id);
CREATE INDEX idx_tickets_status      ON tickets(status);
CREATE INDEX idx_tickets_priority    ON tickets(priority);
CREATE INDEX idx_tickets_customer_id ON tickets(customer_id);
CREATE INDEX idx_tickets_agent_id    ON tickets(agent_id);
CREATE INDEX idx_tickets_category_id ON tickets(category_id);

CREATE TABLE ticket_messages (
    id          BIGSERIAL PRIMARY KEY,
    ticket_id   BIGINT       NOT NULL REFERENCES tickets(id),
    sender_id   BIGINT       REFERENCES users(id),
    content     TEXT         NOT NULL,
    type        VARCHAR(20)  NOT NULL DEFAULT 'USER',
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ticket_messages_ticket_id ON ticket_messages(ticket_id);

CREATE TABLE attachments (
    id          BIGSERIAL PRIMARY KEY,
    ticket_id   BIGINT       NOT NULL REFERENCES tickets(id),
    message_id  BIGINT       REFERENCES ticket_messages(id),
    file_name   VARCHAR(500) NOT NULL,
    file_url    VARCHAR(1000) NOT NULL,
    mime_type   VARCHAR(100) NOT NULL,
    file_size   BIGINT       NOT NULL,
    uploaded_by BIGINT       NOT NULL REFERENCES users(id),
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_attachments_ticket_id  ON attachments(ticket_id);
CREATE INDEX idx_attachments_message_id ON attachments(message_id);

CREATE TABLE approval_requests (
    id              BIGSERIAL PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL REFERENCES tenants(id),
    ticket_id       BIGINT       NOT NULL REFERENCES tickets(id),
    requester_id    BIGINT       NOT NULL REFERENCES users(id),
    approver_id     BIGINT       REFERENCES users(id),
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    justification   TEXT,
    approver_notes  TEXT,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_approval_requests_tenant_id  ON approval_requests(tenant_id);
CREATE INDEX idx_approval_requests_ticket_id  ON approval_requests(ticket_id);
CREATE INDEX idx_approval_requests_status     ON approval_requests(status);

CREATE TABLE refresh_tokens (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users(id),
    token       VARCHAR(500) NOT NULL UNIQUE,
    expires_at  TIMESTAMP    NOT NULL,
    revoked     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_refresh_tokens_token   ON refresh_tokens(token);
CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens(user_id);

CREATE TABLE notifications (
    id          BIGSERIAL PRIMARY KEY,
    tenant_id   BIGINT       NOT NULL REFERENCES tenants(id),
    user_id     BIGINT       NOT NULL REFERENCES users(id),
    title       VARCHAR(255) NOT NULL,
    message     TEXT         NOT NULL,
    read        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_notifications_user_id ON notifications(user_id);
CREATE INDEX idx_notifications_read    ON notifications(read);

INSERT INTO tenants (name, subdomain, settings) VALUES
    ('Acme Corp',   'acme',   '{"maxTicketsPerDay": 100}'),
    ('Beta Company','beta',   '{"maxTicketsPerDay": 50}');

INSERT INTO users (tenant_id, name, email, password_hash, role, first_access)
VALUES (1, 'Super Admin', 'superadmin@tickets.com',
        '$2a$10$WW2OVpQ.XaanPqXNFXTUO.4ntc7.0P1tSCphfbHno3QfP5sfjptd.', 'SUPER_ADMIN', false);

INSERT INTO users (tenant_id, name, email, password_hash, role, first_access)
VALUES (1, 'Admin Acme', 'admin@acme.com',
        '$2a$10$WW2OVpQ.XaanPqXNFXTUO.4ntc7.0P1tSCphfbHno3QfP5sfjptd.', 'ADMIN', false);

INSERT INTO users (tenant_id, name, email, password_hash, role, first_access)
VALUES (1, 'Agent Um', 'agent@acme.com',
        '$2a$10$WW2OVpQ.XaanPqXNFXTUO.4ntc7.0P1tSCphfbHno3QfP5sfjptd.', 'AGENT', false);

INSERT INTO users (tenant_id, name, email, password_hash, role, first_access)
VALUES (1, 'Manager Acme', 'manager@acme.com',
        '$2a$10$WW2OVpQ.XaanPqXNFXTUO.4ntc7.0P1tSCphfbHno3QfP5sfjptd.', 'MANAGER', false);

INSERT INTO users (tenant_id, name, email, password_hash, role, first_access)
VALUES (1, 'Customer Um', 'customer@acme.com',
        '$2a$10$WW2OVpQ.XaanPqXNFXTUO.4ntc7.0P1tSCphfbHno3QfP5sfjptd.', 'CUSTOMER', false);

INSERT INTO categories (tenant_id, name, description, sla_hours)
VALUES (1, 'Suporte Técnico', 'Problemas técnicos gerais', 24),
       (1, 'Financeiro',      'Questões financeiras e pagamentos', 48),
       (1, 'Comercial',       'Dúvidas comerciais e contratos', 72);
