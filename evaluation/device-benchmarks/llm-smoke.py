"""Check the supported Qwen artifact with the LiteRT-LM 0.18.1 Python runtime."""

import argparse
import hashlib
import time
from pathlib import Path

from litert_lm import Engine


EXPECTED_SHA256 = "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e"
SYSTEM_MESSAGE = "You are Vani, a helpful offline assistant. Keep answers concise."


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", type=Path, help="Path to the pinned Qwen .litertlm file")
    args = parser.parse_args()
    with args.model.open("rb") as model:
        if hashlib.file_digest(model, "sha256").hexdigest() != EXPECTED_SHA256:
            raise ValueError("Unexpected model digest.")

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


if __name__ == "__main__":
    main()
