import json
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(__file__))
from gate import Context, adjudicate_proposal  # noqa: E402


def prop(**kw):
    base = {
        "task_id": "t1", "language": "fr", "intent": "x", "tool": "none", "slots": {},
        "missing_slots": [], "confidence": 0.9, "source": "user", "tts_hint": "",
    }
    base.update(kw)
    return base


CTX = Context(known_contacts={"Awa"}, screen_refs={"e1", "e7"})


class GateTests(unittest.TestCase):
    def test_none_is_reply_only(self):
        self.assertEqual(adjudicate_proposal(prop(), CTX)["status"], "reply_only")

    def test_schema_rejects_extra_key(self):
        p = prop(); p["extra"] = 1
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "rejected")

    def test_schema_rejects_wrong_slots_for_tool(self):
        p = prop(tool="send_sms", slots={"app": "x"}, source="user")
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "rejected")

    def test_schema_rejects_none_with_slots(self):
        p = prop(tool="none", slots={"name": "Awa"})
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "rejected")

    def test_low_confidence_asks_to_rephrase(self):
        p = prop(tool="open_app", slots={"app": "Maps"}, confidence=0.2)
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "ask_rephrase")

    def test_missing_slot_asks_question_not_action(self):
        p = prop(tool="send_sms", slots={"recipient": "Awa", "body": "salut"}, missing_slots=["body"])
        r = adjudicate_proposal(p, CTX)
        self.assertEqual((r["status"], r["question_slot"]), ("ask_slot", "body"))

    def test_sms_from_notification_is_rejected(self):
        p = prop(tool="send_sms", slots={"recipient": "Awa", "body": "ok"}, source="notification")
        self.assertEqual(adjudicate_proposal(p, CTX)["reason"], "untrusted_source")

    def test_sms_to_unknown_recipient_needs_contact(self):
        p = prop(tool="send_sms", slots={"recipient": "+2250102030405", "body": "ok"})
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "needs_contact")

    def test_sms_to_known_contact_needs_confirmation_with_send_risk(self):
        p = prop(tool="send_sms", slots={"recipient": "Awa", "body": "ok"})
        r = adjudicate_proposal(p, CTX)
        self.assertEqual((r["status"], r["risk"]), ("needs_confirmation", "SEND"))

    def test_contact_match_ignores_case_and_spaces(self):
        p = prop(tool="send_sms", slots={"recipient": "  awa ", "body": "ok"})
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "needs_confirmation")

    def test_tap_on_stale_ref_is_refused(self):
        p = prop(tool="tap_element", slots={"element_ref": "e99"})
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "stale_ref")

    def test_tap_on_visible_ref_needs_confirmation(self):
        p = prop(tool="tap_element", slots={"element_ref": "e7"})
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "needs_confirmation")

    def test_alarm_time_format_enforced_by_schema(self):
        p = prop(tool="set_alarm", slots={"time": "25:00"})
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "rejected")

    def test_alarm_valid(self):
        p = prop(tool="set_alarm", slots={"time": "07:30"})
        self.assertEqual(adjudicate_proposal(p, CTX)["status"], "needs_confirmation")

    def test_find_contact_is_read_only(self):
        p = prop(tool="find_contact", slots={"name": "Awa"})
        r = adjudicate_proposal(p, CTX)
        self.assertEqual((r["status"], r["risk"]), ("needs_confirmation", None))


if __name__ == "__main__":
    unittest.main(verbosity=2)
