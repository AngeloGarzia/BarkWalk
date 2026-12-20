-- Élargit taille / énergie / sociabilité à 5 niveaux (UI + seed dense).

ALTER TABLE dogs DROP CONSTRAINT IF EXISTS dogs_size_category_check;
ALTER TABLE dogs
    ADD CONSTRAINT dogs_size_category_check
    CHECK (size_category IN ('TINY', 'SMALL', 'MEDIUM', 'LARGE', 'GIANT'));

ALTER TABLE dogs DROP CONSTRAINT IF EXISTS dogs_energy_level_check;
ALTER TABLE dogs
    ADD CONSTRAINT dogs_energy_level_check
    CHECK (energy_level IN ('VERY_LOW', 'LOW', 'MEDIUM', 'HIGH', 'VERY_HIGH'));

ALTER TABLE dogs DROP CONSTRAINT IF EXISTS dogs_sociability_dogs_check;
ALTER TABLE dogs
    ADD CONSTRAINT dogs_sociability_dogs_check
    CHECK (sociability_dogs IN ('EXCELLENT', 'GOOD', 'AVERAGE', 'FRAGILE', 'UNKNOWN'));

ALTER TABLE dogs DROP CONSTRAINT IF EXISTS dogs_sociability_humans_check;
ALTER TABLE dogs
    ADD CONSTRAINT dogs_sociability_humans_check
    CHECK (sociability_humans IN ('EXCELLENT', 'GOOD', 'AVERAGE', 'FRAGILE', 'UNKNOWN'));

ALTER TABLE walks DROP CONSTRAINT IF EXISTS walks_accepted_sizes_valid;
ALTER TABLE walks
    ADD CONSTRAINT walks_accepted_sizes_valid
    CHECK (
        cardinality(accepted_sizes) >= 1
        AND accepted_sizes <@ ARRAY['TINY', 'SMALL', 'MEDIUM', 'LARGE', 'GIANT']::TEXT[]
    );

ALTER TABLE walks DROP CONSTRAINT IF EXISTS walks_accepted_energy_valid;
ALTER TABLE walks
    ADD CONSTRAINT walks_accepted_energy_valid
    CHECK (
        cardinality(accepted_energy) >= 1
        AND accepted_energy <@ ARRAY['VERY_LOW', 'LOW', 'MEDIUM', 'HIGH', 'VERY_HIGH']::TEXT[]
    );

ALTER TABLE walks DROP CONSTRAINT IF EXISTS walks_min_sociability_check;
ALTER TABLE walks
    ADD CONSTRAINT walks_min_sociability_check
    CHECK (
        min_sociability_dogs IS NULL
        OR min_sociability_dogs IN ('EXCELLENT', 'GOOD', 'AVERAGE', 'FRAGILE', 'UNKNOWN')
    );
