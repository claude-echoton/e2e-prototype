CREATE TABLE run_log (
    run_id TEXT NOT NULL REFERENCES run (id),
    nr INTEGER NOT NULL,
    time TEXT NOT NULL,
    object_type TEXT NOT NULL,
    object_id TEXT NOT NULL,
    handler TEXT NOT NULL,
    params TEXT NOT NULL,
    PRIMARY KEY (run_id, nr)
);
