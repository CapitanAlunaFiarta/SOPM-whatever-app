-- 012: siguranță: blocarea unui utilizator și raportarea mesajelor/profilurilor către administrator.
-- Se poate rula de mai multe ori; nu șterge și nu modifică date existente.

-- 1) Cine pe cine a blocat. Cel blocat nu-ți mai vede profilul, nu-ți mai poate trimite cereri, mesaje sau invitații
--    (acestea cer prietenie, iar blocarea o șterge), iar tu nu-i mai vezi mesajele din comunitate.
CREATE TABLE IF NOT EXISTS user_blocks (
    blocker_email VARCHAR(150) NOT NULL REFERENCES users(email) ON DELETE CASCADE,
    blocked_email VARCHAR(150) NOT NULL REFERENCES users(email) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (blocker_email, blocked_email),
    CONSTRAINT chk_user_blocks_people CHECK (blocker_email <> blocked_email)
);
CREATE INDEX IF NOT EXISTS idx_user_blocks_blocked ON user_blocks(blocked_email);

-- 2) Rapoartele trimise administratorului. Textul mesajului e copiat, ca administratorul să-l vadă și dacă autorul îl
--    șterge între timp. kind: CHAT (comunitate), DIRECT (mesaj privat), TASK (chatul unei activități), USER (profil).
CREATE TABLE IF NOT EXISTS reports (
    id BIGSERIAL PRIMARY KEY,
    reporter_email VARCHAR(150) NOT NULL REFERENCES users(email) ON DELETE CASCADE,
    reported_email VARCHAR(150) REFERENCES users(email) ON DELETE CASCADE,
    kind VARCHAR(10) NOT NULL,
    message_id BIGINT,
    message_text VARCHAR(2000),
    reason VARCHAR(15) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ,
    CONSTRAINT chk_reports_kind CHECK (kind IN ('CHAT', 'DIRECT', 'TASK', 'USER')),
    CONSTRAINT chk_reports_reason CHECK (reason IN ('SPAM', 'HARASSMENT', 'INAPPROPRIATE', 'OTHER'))
);
-- Același lucru raportat de două ori de același om rămâne un singur raport deschis.
CREATE UNIQUE INDEX IF NOT EXISTS uq_reports_open
    ON reports (reporter_email, kind, COALESCE(message_id, 0), COALESCE(reported_email, '')) WHERE resolved_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_reports_open ON reports(id) WHERE resolved_at IS NULL;

-- 3) Supabase: tabelele noi nu sunt expuse prin Data API (ca în migrările anterioare). Pe un Postgres obișnuit nu face nimic.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon')
       AND EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        EXECUTE 'ALTER TABLE user_blocks ENABLE ROW LEVEL SECURITY';
        EXECUTE 'ALTER TABLE reports ENABLE ROW LEVEL SECURITY';
        EXECUTE 'REVOKE ALL ON user_blocks, reports FROM anon, authenticated';
        EXECUTE 'REVOKE ALL ON SEQUENCE reports_id_seq FROM anon, authenticated';
    END IF;
END $$;
