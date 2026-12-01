-- Abgebrochene Läufe (erkennbar an der Meldung) bekommen die Fehlerklasse abort
UPDATE run SET error_class = 'abort' WHERE error_class IS NULL AND status = 'failed' AND error_message = 'Vom Nutzer abgebrochen';
