-- Keep only attributes supported by each sport before applying data constraints.
UPDATE sport_profiles SET grade=NULL
 WHERE sport NOT IN ('BADMINTON','TENNIS') OR grade NOT IN ('A','B','C','D','E');
UPDATE sport_profiles SET primary_position='',secondary_position='' WHERE sport<>'FUTSAL';
UPDATE sport_profiles SET primary_position=''
 WHERE sport='FUTSAL' AND primary_position NOT IN ('','GK','FW','MF','DF');
UPDATE sport_profiles SET secondary_position=''
 WHERE sport='FUTSAL' AND (secondary_position NOT IN ('','GK','FW','MF','DF')
                          OR primary_position='' OR secondary_position=primary_position);
UPDATE memberships SET skill_grade=NULL
 WHERE club_id IN (SELECT id FROM clubs WHERE sport NOT IN ('BADMINTON','TENNIS'))
       OR skill_grade NOT IN ('A','B','C','D','E');

ALTER TABLE sport_profiles ADD CONSTRAINT ck_profile_sport
 CHECK (sport IN ('BADMINTON','TENNIS','FUTSAL','RUNNING','BASKETBALL','VOLLEYBALL','OTHER'));
ALTER TABLE sport_profiles ADD CONSTRAINT ck_profile_grade_value
 CHECK (grade IS NULL OR grade IN ('A','B','C','D','E'));
ALTER TABLE sport_profiles ADD CONSTRAINT ck_profile_grade_sport
 CHECK (sport IN ('BADMINTON','TENNIS') OR grade IS NULL);
ALTER TABLE sport_profiles ADD CONSTRAINT ck_profile_position_sport
 CHECK (sport='FUTSAL' OR (primary_position='' AND secondary_position=''));
ALTER TABLE sport_profiles ADD CONSTRAINT ck_profile_position_value
 CHECK (primary_position IN ('','GK','FW','MF','DF') AND secondary_position IN ('','GK','FW','MF','DF'));
ALTER TABLE sport_profiles ADD CONSTRAINT ck_profile_position_pair
 CHECK (secondary_position='' OR (primary_position<>'' AND secondary_position<>primary_position));
-- CHECK cannot reference clubs in either MySQL or H2. Club sport eligibility is enforced by
-- MatchService under the club lock; this constraint protects the grade alphabet at storage level.
ALTER TABLE memberships ADD CONSTRAINT ck_membership_skill_value
 CHECK (skill_grade IS NULL OR skill_grade IN ('A','B','C','D','E'));
