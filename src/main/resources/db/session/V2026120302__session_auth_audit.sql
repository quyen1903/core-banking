create table audit_event (
    event_id uuid primary key,
    occurred_at timestamptz not null,
    schema_version integer not null default 1,
    actor_type varchar(32) not null,
    actor_id varchar(128),
    action varchar(100) not null,
    target_type varchar(64),
    target_id varchar(128),
    outcome varchar(16) not null,
    reason_code varchar(100),
    correlation_id varchar(100) not null,
    channel varchar(32),
    source_ip inet,
    approval_id uuid,
    details jsonb not null default '{}'::jsonb,
    constraint ck_audit_event_schema_version check (schema_version > 0),
    constraint ck_audit_event_outcome check (
        outcome in ('SUCCESS', 'FAILURE', 'DENIED')
    ),
    constraint ck_audit_event_details check (jsonb_typeof(details) = 'object')
);

create index ix_audit_event_time on audit_event (occurred_at);
create index ix_audit_event_actor
    on audit_event (actor_type, actor_id, occurred_at);
create index ix_audit_event_target
    on audit_event (target_type, target_id, occurred_at);
create index ix_audit_event_correlation on audit_event (correlation_id);
