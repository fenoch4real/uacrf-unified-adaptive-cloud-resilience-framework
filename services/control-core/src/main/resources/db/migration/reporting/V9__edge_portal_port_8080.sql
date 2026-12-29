ALTER TABLE reporting.billing_gateway_config
    ALTER COLUMN public_base_url SET DEFAULT 'http://localhost:8080';

UPDATE reporting.billing_gateway_config
SET public_base_url = 'http://localhost:8080'
WHERE public_base_url = 'http://localhost:8081';
