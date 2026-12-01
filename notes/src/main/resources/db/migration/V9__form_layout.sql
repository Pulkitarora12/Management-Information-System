-- How a custom form is laid out when people fill it in: VERTICAL (one field per row),
-- HORIZONTAL (fields wrap, as many per row as fit) or TWO_COLUMN (two per row on wide screens).
-- Existing forms keep the single-column look.
ALTER TABLE form_definition ADD COLUMN layout VARCHAR(20) NOT NULL DEFAULT 'VERTICAL';
