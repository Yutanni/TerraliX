-- A imobiliária não tem mais corretores nem agências: quem vende é sempre o dono, que recebe tudo menos o imposto.
-- O backup feito antes desta mudança ainda tem o que sai aqui.
DROP TABLE property_commissions;
DROP TABLE property_reviews;
DROP TABLE property_mandates;
DROP TABLE property_brokers;
DROP TABLE property_agency_members;
DROP TABLE property_agencies;

ALTER TABLE property_listings DROP COLUMN announcer_uuid;
ALTER TABLE property_sales DROP COLUMN broker_uuid;
ALTER TABLE property_sales DROP COLUMN commission;
ALTER TABLE property_financings DROP COLUMN broker_uuid;
ALTER TABLE property_financings DROP COLUMN commission_percent;
ALTER TABLE property_financings DROP COLUMN leader_uuid;
ALTER TABLE property_financings DROP COLUMN leader_percent;
