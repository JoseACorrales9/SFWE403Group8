ALTER TABLE programs ADD COLUMN other_requirements VARCHAR(4000) NOT NULL DEFAULT '';
CREATE TABLE program_offerings (
 program_id BIGINT NOT NULL REFERENCES programs(id) ON DELETE CASCADE,
 campus VARCHAR(30) NOT NULL CHECK (campus IN ('Main','Online','Distance')),
 term VARCHAR(80) NOT NULL,
 PRIMARY KEY(program_id,campus,term));
INSERT INTO program_offerings(program_id,campus,term) SELECT id,campus,term FROM programs;

ALTER TABLE applications ADD COLUMN campus VARCHAR(30);
ALTER TABLE applications ADD COLUMN term VARCHAR(80);
UPDATE applications SET campus=(SELECT campus FROM programs WHERE programs.id=applications.program_id),
 term=(SELECT term FROM programs WHERE programs.id=applications.program_id);
ALTER TABLE applications ALTER COLUMN campus SET NOT NULL;
ALTER TABLE applications ALTER COLUMN term SET NOT NULL;
ALTER TABLE applications ADD CONSTRAINT application_offering_fk FOREIGN KEY(program_id,campus,term)
 REFERENCES program_offerings(program_id,campus,term);

CREATE TABLE advisor_colleges (
 account_id BIGINT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
 college VARCHAR(200) NOT NULL, PRIMARY KEY(account_id,college));
CREATE TABLE program_advisors (
 account_id BIGINT NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
 program_id BIGINT NOT NULL REFERENCES programs(id) ON DELETE CASCADE,
 PRIMARY KEY(account_id,program_id));

-- Fixture-only evaluator and Graduate College data sources; no workflow is implied.
CREATE TABLE emulated_reviewer_assignments (
 reviewer_id BIGINT NOT NULL REFERENCES accounts(id),
 application_id BIGINT NOT NULL REFERENCES applications(id),
 recommendation VARCHAR(30) NOT NULL,
 PRIMARY KEY(reviewer_id,application_id));
CREATE TABLE emulated_active_students (
 student_key VARCHAR(40) PRIMARY KEY,
 application_id BIGINT UNIQUE NOT NULL REFERENCES applications(id),
 term VARCHAR(80) NOT NULL);
CREATE TABLE emulated_seed_history (
 fixture_version VARCHAR(80) PRIMARY KEY,
 loaded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP);
