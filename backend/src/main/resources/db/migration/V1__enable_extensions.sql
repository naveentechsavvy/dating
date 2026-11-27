-- PostGIS provides the geography type and spatial indexes used for distance-based matching.
-- In managed production databases this may need to be enabled by a DBA/superuser beforehand.
CREATE EXTENSION IF NOT EXISTS postgis;
