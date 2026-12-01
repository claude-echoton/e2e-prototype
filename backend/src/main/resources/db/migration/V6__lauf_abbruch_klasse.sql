-- Abgebrochene Läufe hatten bisher keine Fehlerklasse
UPDATE lauf SET fehlerklasse = 'abbruch' WHERE fehlerklasse IS NULL AND status = 'fehlgeschlagen' AND fehlermeldung = 'Vom Nutzer abgebrochen';
