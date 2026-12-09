-- 015: dovezile unui ban: mesajele celui raportat, copiate în momentul deciziei (rămân și dacă mesajele se șterg).
-- Listă JSON de {place, title, text, at, reported}; o văd adminul și cel cu ban. Se poate rula de mai multe ori.
ALTER TABLE users ADD COLUMN IF NOT EXISTS ban_evidence JSONB;
