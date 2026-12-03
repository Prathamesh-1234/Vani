"""Check a pinned Vani model with the LiteRT-LM 0.18.1 Python runtime."""

import argparse
import hashlib
import time
from pathlib import Path

from litert_lm import Engine


MODEL_NAMES = {
    "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e": "Qwen 2.5 1.5B",
    "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c": "Gemma 4 E2B",
}
SYSTEM_MESSAGE = "You are Vani, a helpful offline assistant. Keep answers concise."


def directions(destination: str) -> str:
    """Suggest Maps directions to a user-requested destination.

    Args:
        destination: Place or address supplied by the user.
    """
    raise AssertionError("The model must not execute a tool.")


def set_timer(seconds: str) -> str:
    """Suggest opening Clock for a countdown.

    Args:
        seconds: Whole seconds written as digits.
    """
    raise AssertionError("The model must not execute a tool.")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", type=Path, help="Path to a pinned Vani .litertlm file")
    args = parser.parse_args()
    with args.model.open("rb") as model:
        name = MODEL_NAMES.get(hashlib.file_digest(model, "sha256").hexdigest())
        if name is None:
            raise ValueError("Unexpected model digest.")
    print(f"Verified {name}", flush=True)

    started = time.monotonic()
    with Engine(str(args.model.resolve()), max_num_tokens=3072) as engine:
        print(f"Engine initialized in {time.monotonic() - started:.1f} s", flush=True)
        with engine.create_conversation(
            system_message=SYSTEM_MESSAGE, automatic_tool_calling=False, max_output_tokens=96
        ) as conversation:
            answer = str(conversation.send_message("How do solar panels generate electricity? Explain in two short sentences."))
        if "sunlight" not in answer.lower() or "electric" not in answer.lower():
            raise AssertionError(f"Unexpected explanation: {answer}")
        print(answer, flush=True)

        with engine.create_conversation(
            system_message=SYSTEM_MESSAGE,
            messages=[
                {"role": "user", "content": [{"type": "text", "text": "My project is called Sunrise."}]},
                {"role": "assistant", "content": [{"type": "text", "text": "Got it."}]},
            ],
            automatic_tool_calling=False,
            max_output_tokens=32,
        ) as conversation:
            follow_up = str(conversation.send_message("What is my project called? Give just the name."))
        if "sunrise" not in follow_up.lower():
            raise AssertionError(f"Follow-up lost the context: {follow_up}")
        print(f"Follow-up: {follow_up}", flush=True)

        with engine.create_conversation(
            system_message=SYSTEM_MESSAGE + " If the user requests an Android action, select the appropriate tool.",
            tools=[directions, set_timer],
            automatic_tool_calling=False,
            max_output_tokens=96,
        ) as conversation:
            proposed = conversation.send_message(
                "I need to find my way to Delhi Station. Please open directions to Delhi Station."
            ).tool_calls
        if len(proposed) != 1 or proposed[0].name != "directions":
            raise AssertionError(f"Expected exactly one directions proposal, got {proposed}")
        if "delhi station" not in str(proposed[0].arguments.get("destination")).lower():
            raise AssertionError(f"Incorrect destination: {proposed[0].arguments}")
        print("Directions proposal validated without executing a tool.", flush=True)


if __name__ == "__main__":
    main()
