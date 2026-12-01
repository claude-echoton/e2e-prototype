CREATE TABLE run (
    id TEXT PRIMARY KEY,
    scenario_id TEXT NOT NULL,
    package_version TEXT NOT NULL,
    name TEXT,
    status TEXT NOT NULL,
    error_class TEXT,
    error_message TEXT,
    created_at TEXT NOT NULL,
    started_at TEXT,
    finished_at TEXT
);

CREATE TABLE run_event (
    run_id TEXT NOT NULL REFERENCES run (id),
    nr INTEGER NOT NULL,
    time TEXT NOT NULL,
    type TEXT NOT NULL,
    data TEXT NOT NULL,
    PRIMARY KEY (run_id, nr)
);

CREATE INDEX run_created_at ON run (created_at);
