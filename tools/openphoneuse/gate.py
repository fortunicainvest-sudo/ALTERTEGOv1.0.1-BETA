"""
OpenPhoneUse — gate v2 (remplace le stub adjudicate.py).

Le modèle propose ; ce module décide. Aucune action n'est exécutée ici : le gate renvoie un statut
que l'app traduit en question, en demande de confirmation, ou en refus.

Statuts possibles :
  rejected        proposition invalide, ou source non fiable pour cet outil
  reply_only      tool == "none" : pas d'action, réponse conversationnelle
  ask_slot        un champ requis manque : poser la question `question_slot`
  ask_rephrase    confiance trop basse : demander à reformuler
  needs_contact   send_sms dont le destinataire n'est pas un contact connu
  stale_ref       tap_element sur une référence absente de l'écran courant
  needs_confirmation  action valide ; l'utilisateur doit confirmer (toujours)
"""
from __future__ import annotations

import json
import os
import unicodedata
from dataclasses import dataclass, field
from typing import Any

try:
    import jsonschema
except ImportError:  # pragma: no cover
    jsonschema = None

HERE = os.path.dirname(os.path.abspath(__file__))
SCHEMA_PATH = os.path.join(HERE, "..", "..", "app", "src", "main", "assets", "localintent", "proposal_schema.v2.json")

CONFIDENCE_MIN = 0.5
MAX_BODY_CHARS = 500

# Catégorie de risque par outil, alignée sur RiskCategory de ALTEREGO (MONEY, SECURITY, DELETE, SEND, CHANGE).
RISK_BY_TOOL = {
    "send_sms": "SEND",
    "tap_element": "CHANGE",
    "set_alarm": "CHANGE",
    "open_app": "CHANGE",
    "find_contact": None,  # lecture seule
    "none": None,
}

# Outils qui n'acceptent une proposition que si l'utilisateur l'a formulée directement.
# Un texte lu à l'écran ou dans une notification ne doit jamais déclencher une action sensible.
USER_ONLY_TOOLS = {"send_sms", "tap_element"}


@dataclass
class Context:
    """État connu du téléphone au moment de la proposition."""
    known_contacts: set[str] = field(default_factory=set)   # noms résolus via find_contact / carnet
    screen_refs: set[str] = field(default_factory=set)      # éléments visibles, ex. {"e1", "e7"}


_validator = None


def _schema_validator():
    global _validator
    if _validator is None:
        if jsonschema is None:
            raise RuntimeError("jsonschema requis pour valider les propositions")
        with open(SCHEMA_PATH, encoding="utf-8") as f:
            schema = json.load(f)
        _validator = jsonschema.Draft202012Validator(schema)
    return _validator


def _norm(name: str) -> str:
    """Contact names match ignoring case, surrounding spaces and Unicode composition (same rule as ProposalGate.kt)."""
    return unicodedata.normalize("NFC", name.strip()).lower()


def _result(status: str, **extra: Any) -> dict:
    return {"status": status, **extra}


def adjudicate_proposal(proposal: Any, ctx: Context | None = None) -> dict:
    ctx = ctx or Context()

    # 1. Forme : le schéma est la première barrière.
    if not isinstance(proposal, dict):
        return _result("rejected", reason="not_an_object")
    errors = sorted(_schema_validator().iter_errors(proposal), key=lambda e: list(e.path))
    if errors:
        return _result("rejected", reason="schema", detail=errors[0].message)

    tool = proposal["tool"]
    slots = proposal["slots"]

    # 2. Pas d'action demandée.
    if tool == "none":
        return _result("reply_only")

    # 3. Confiance.
    if proposal["confidence"] < CONFIDENCE_MIN:
        return _result("ask_rephrase", confidence=proposal["confidence"])

    # 4. Champs manquants annoncés par le modèle : on pose la question, on n'invente rien.
    if proposal["missing_slots"]:
        return _result("ask_slot", question_slot=proposal["missing_slots"][0])

    # 5. Source : une action sensible ne vient que de l'utilisateur.
    if tool in USER_ONLY_TOOLS and proposal["source"] != "user":
        return _result("rejected", reason="untrusted_source", source=proposal["source"])

    # 6. Vérifications propres à l'outil (ce que le schéma ne peut pas exprimer).
    if tool == "send_sms":
        if len(slots["body"]) > MAX_BODY_CHARS:
            return _result("rejected", reason="body_too_long")
        if _norm(slots["recipient"]) not in {_norm(c) for c in ctx.known_contacts}:
            return _result("needs_contact", recipient=slots["recipient"])

    if tool == "tap_element" and slots["element_ref"] not in ctx.screen_refs:
        return _result("stale_ref", element_ref=slots["element_ref"])

    # 7. Action valide : confirmation obligatoire, avec la catégorie de risque pour l'interface.
    return _result("needs_confirmation", proposal=proposal, risk=RISK_BY_TOOL[tool])


if __name__ == "__main__":
    import sys
    data = json.load(sys.stdin)
    print(json.dumps(adjudicate_proposal(data), ensure_ascii=False, indent=2))
