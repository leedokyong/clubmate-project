ALTER TABLE clubs ADD COLUMN address VARCHAR(200) NOT NULL DEFAULT '';
-- Keep existing location information available when upgrading an existing club.
UPDATE clubs SET address=venue WHERE address='';
