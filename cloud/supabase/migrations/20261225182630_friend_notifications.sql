-- A private rolling inbox. Never duplicate message text, SDP, audio or tokens.
CREATE TABLE bhshai.notifications (
 seq bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 owner text NOT NULL REFERENCES bhshai.accounts(id) ON DELETE CASCADE,
 peer text NOT NULL REFERENCES bhshai.accounts(id) ON DELETE CASCADE,
 kind text NOT NULL CHECK(kind IN ('message','follow','missed')),
 sent bigint NOT NULL,
 message_seq bigint,
 seen boolean NOT NULL DEFAULT false,
 CHECK (owner<>peer)
);
ALTER TABLE bhshai.notifications ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON bhshai.notifications FROM PUBLIC;
CREATE INDEX notifications_inbox ON bhshai.notifications(owner,seq DESC);
CREATE INDEX notifications_actor ON bhshai.notifications(peer,owner);
CREATE FUNCTION bhshai.social_event() RETURNS trigger
LANGUAGE plpgsql SET search_path = '' AS $$
BEGIN
 IF TG_TABLE_NAME='messages' THEN
   INSERT INTO bhshai.notifications(owner,peer,kind,sent,message_seq)
    VALUES(NEW.recipient,NEW.sender,'message',NEW.sent,NEW.seq);
 ELSIF TG_TABLE_NAME='follows' THEN
   INSERT INTO bhshai.notifications(owner,peer,kind,sent)
    VALUES(NEW.creator,NEW.fan,'follow',NEW.since);
 ELSIF TG_TABLE_NAME='receipts' THEN
   UPDATE bhshai.notifications SET seen=true
    WHERE owner=NEW.owner AND peer=NEW.peer AND NOT seen AND message_seq<=NEW.seen;
 ELSIF TG_TABLE_NAME='blocks' THEN
   DELETE FROM bhshai.notifications WHERE (owner=NEW.owner AND peer=NEW.peer) OR (peer=NEW.owner AND owner=NEW.peer);
 ELSIF TG_TABLE_NAME='notifications' THEN
   DELETE FROM bhshai.notifications WHERE owner=NEW.owner AND seq<=(
     SELECT seq FROM bhshai.notifications WHERE owner=NEW.owner ORDER BY seq DESC OFFSET 100 LIMIT 1);
 END IF;
 RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION bhshai.social_event() FROM PUBLIC;
CREATE TRIGGER notify_message AFTER INSERT ON bhshai.messages FOR EACH ROW EXECUTE FUNCTION bhshai.social_event();
CREATE TRIGGER notify_follow AFTER INSERT ON bhshai.follows FOR EACH ROW EXECUTE FUNCTION bhshai.social_event();
CREATE TRIGGER read_message AFTER INSERT OR UPDATE ON bhshai.receipts FOR EACH ROW EXECUTE FUNCTION bhshai.social_event();
CREATE TRIGGER hide_blocked AFTER INSERT ON bhshai.blocks FOR EACH ROW EXECUTE FUNCTION bhshai.social_event();
CREATE TRIGGER cap_notifications AFTER INSERT ON bhshai.notifications FOR EACH ROW EXECUTE FUNCTION bhshai.social_event();
