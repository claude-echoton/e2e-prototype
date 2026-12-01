CREATE TABLE lauf_undo (
    lauf_id TEXT NOT NULL REFERENCES lauf (id),
    nr INTEGER NOT NULL,
    zeit TEXT NOT NULL,
    typ TEXT NOT NULL,
    objekt_id TEXT NOT NULL,
    handler TEXT NOT NULL,
    params TEXT NOT NULL,
    PRIMARY KEY (lauf_id, nr)
);
