CREATE TABLE lauf (
    id TEXT PRIMARY KEY,
    szenario_id TEXT NOT NULL,
    paket_version TEXT NOT NULL,
    name TEXT,
    status TEXT NOT NULL,
    fehlerklasse TEXT,
    fehlermeldung TEXT,
    angelegt_am TEXT NOT NULL,
    gestartet_am TEXT,
    beendet_am TEXT
);

CREATE TABLE lauf_ereignis (
    lauf_id TEXT NOT NULL REFERENCES lauf (id),
    nr INTEGER NOT NULL,
    zeit TEXT NOT NULL,
    typ TEXT NOT NULL,
    daten TEXT NOT NULL,
    PRIMARY KEY (lauf_id, nr)
);

CREATE INDEX lauf_angelegt ON lauf (angelegt_am);
