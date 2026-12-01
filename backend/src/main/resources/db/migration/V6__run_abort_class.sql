-- Aborted runs (recognizable by the message) get the error class abort
UPDATE run SET error_class = 'abort' WHERE error_class IS NULL AND status = 'failed' AND error_message = 'Vom Nutzer abgebrochen';
