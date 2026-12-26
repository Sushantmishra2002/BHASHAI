-- Version changes on upload. Existing photos use their owner ID as their initial version.
ALTER TABLE bhshai.accounts ADD COLUMN photo_tag text;
ALTER TABLE bhshai.voice_calls
  ADD COLUMN caller_media text NOT NULL DEFAULT 'rtc',
  ADD COLUMN media text NOT NULL DEFAULT 'rtc',
  ADD COLUMN media_key text;
