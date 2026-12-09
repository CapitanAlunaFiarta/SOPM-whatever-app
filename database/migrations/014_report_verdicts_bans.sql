-- 014: decizia adminului la un raport (nevinovat / vinovat parțial / ban total) și ban-ul contului.
-- Se poate rula de mai multe ori; doar adaugă coloane (rapoartele vechi rămân fără decizie).

-- 1) Ban-ul curent al contului. Activ cât timp banned_at e completat și banned_until e în viitor;
--    banned_until gol = ban total (până îl scoate adminul). Cine are ban se poate conecta, dar vede doar
--    pagina cu motivul și perioada.
ALTER TABLE users ADD COLUMN IF NOT EXISTS banned_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN IF NOT EXISTS banned_until TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN IF NOT EXISTS ban_reason VARCHAR(500);

-- 2) Decizia păstrată pe raport (și pe celelalte rapoarte închise odată cu el).
ALTER TABLE reports ADD COLUMN IF NOT EXISTS verdict VARCHAR(10);
ALTER TABLE reports ADD COLUMN IF NOT EXISTS verdict_note VARCHAR(500);
ALTER TABLE reports ADD COLUMN IF NOT EXISTS ban_days INTEGER;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_reports_verdict') THEN
        ALTER TABLE reports ADD CONSTRAINT chk_reports_verdict CHECK (verdict IN ('INNOCENT', 'PARTIAL', 'TOTAL'));
    END IF;
END $$;
