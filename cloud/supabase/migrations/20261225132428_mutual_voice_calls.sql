-- Both follow rows must exist throughout a call. Unfollow, block and
-- session deletion cascade immediately, including pending invitations.
CREATE TABLE bhshai.voice_calls (
  id text PRIMARY KEY,
  caller text NOT NULL,
  callee text NOT NULL,
  dialing text NOT NULL REFERENCES bhshai.sessions(hash) ON DELETE CASCADE,
  answering text REFERENCES bhshai.sessions(hash) ON DELETE CASCADE,
  expires bigint NOT NULL,
  caller_alive bigint NOT NULL,
  callee_alive bigint NOT NULL,
  offer text,
  answer text,
  CHECK (caller <> callee),
  FOREIGN KEY (caller, callee) REFERENCES bhshai.follows(fan, creator) ON DELETE CASCADE,
  FOREIGN KEY (callee, caller) REFERENCES bhshai.follows(fan, creator) ON DELETE CASCADE
);
CREATE INDEX voice_call_recipient ON bhshai.voice_calls(callee);
CREATE INDEX voice_call_sender ON bhshai.voice_calls(caller);
CREATE INDEX voice_dial_session ON bhshai.voice_calls(dialing);
CREATE INDEX voice_answer_session ON bhshai.voice_calls(answering);
CREATE INDEX voice_expiration ON bhshai.voice_calls(expires);
-- Reserve both accounts in one statement, even for simultaneous calls.
CREATE TABLE bhshai.voice_slots (
  participant text PRIMARY KEY,
  call_id text NOT NULL REFERENCES bhshai.voice_calls(id) ON DELETE CASCADE
);
CREATE INDEX voice_slot_calls ON bhshai.voice_slots(call_id);
ALTER TABLE bhshai.voice_calls ENABLE ROW LEVEL SECURITY;
ALTER TABLE bhshai.voice_slots ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON bhshai.voice_calls, bhshai.voice_slots FROM PUBLIC;
