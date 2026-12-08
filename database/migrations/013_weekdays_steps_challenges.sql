-- 013: repetarea în anumite zile ale săptămânii, sub-pași (checklist) la activități și provocări săptămânale între prieteni.
-- Se poate rula de mai multe ori; nu șterge și nu modifică date existente (activitățile vechi nu au zile alese).

-- 1) Zilele în care revine o activitate săptămânală (mască de biți: luni = 1, marți = 2, miercuri = 4, joi = 8,
--    vineri = 16, sâmbătă = 32, duminică = 64). 0 = nicio zi aleasă: revine la N săptămâni după finalizare, ca înainte.
ALTER TABLE tasks ADD COLUMN IF NOT EXISTS repeat_days SMALLINT NOT NULL DEFAULT 0;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_tasks_repeat_days') THEN
        ALTER TABLE tasks ADD CONSTRAINT chk_tasks_repeat_days CHECK (repeat_days BETWEEN 0 AND 127);
    END IF;
END $$;

-- 2) Sub-pașii unei activități, în ordine. Îi bifează oricare membru; la o activitate recurentă se debifează când
--    activitatea revine.
CREATE TABLE IF NOT EXISTS task_steps (
    id BIGSERIAL PRIMARY KEY,
    task_id BIGINT NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    position SMALLINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    done_at TIMESTAMPTZ,
    done_by VARCHAR(150) REFERENCES users(email) ON DELETE SET NULL
);
CREATE INDEX IF NOT EXISTS idx_task_steps_task ON task_steps(task_id, position);

-- 3) Provocări săptămânale: cine termină mai multe activități (opțional dintr-o singură categorie) de luni până
--    duminică. Organizatorul e membru; prietenii invitați acceptă sau refuză.
CREATE TABLE IF NOT EXISTS challenges (
    id BIGSERIAL PRIMARY KEY,
    owner_email VARCHAR(150) NOT NULL REFERENCES users(email) ON DELETE CASCADE,
    title VARCHAR(80) NOT NULL,
    category VARCHAR(20),
    week_start DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_challenges_monday CHECK (EXTRACT(ISODOW FROM week_start) = 1)
);
CREATE INDEX IF NOT EXISTS idx_challenges_week ON challenges(week_start);

CREATE TABLE IF NOT EXISTS challenge_members (
    challenge_id BIGINT NOT NULL REFERENCES challenges(id) ON DELETE CASCADE,
    user_email VARCHAR(150) NOT NULL REFERENCES users(email) ON DELETE CASCADE,
    status VARCHAR(10) NOT NULL DEFAULT 'INVITED',
    invited_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (challenge_id, user_email),
    CONSTRAINT chk_challenge_members_status CHECK (status IN ('INVITED', 'ACCEPTED', 'DECLINED'))
);
CREATE INDEX IF NOT EXISTS idx_challenge_members_user ON challenge_members(user_email);

-- 4) Supabase: tabelele noi nu sunt expuse prin Data API (ca în migrările anterioare). Pe un Postgres obișnuit nu face nimic.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon')
       AND EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        EXECUTE 'ALTER TABLE task_steps ENABLE ROW LEVEL SECURITY';
        EXECUTE 'ALTER TABLE challenges ENABLE ROW LEVEL SECURITY';
        EXECUTE 'ALTER TABLE challenge_members ENABLE ROW LEVEL SECURITY';
        EXECUTE 'REVOKE ALL ON task_steps, challenges, challenge_members FROM anon, authenticated';
        EXECUTE 'REVOKE ALL ON SEQUENCE task_steps_id_seq, challenges_id_seq FROM anon, authenticated';
    END IF;
END $$;
