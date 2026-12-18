"""Quick desktop check of an MNN LLM package with the same MNN version used for the Android build.

Usage: python test_llm_pc.py <model_dir_with_config.json> [max_new_tokens] [prompt]
Prints the answer plus tokens/sec so a suspect package can be judged before pushing it to a phone.
"""

import sys
import time
from pathlib import Path

import _mnncengine.llm as _native
from MNN.llm import Llm


def main() -> int:
    if len(sys.argv) < 2:
        print(__doc__)
        return 2

    model_dir = Path(sys.argv[1])
    max_new_tokens = int(sys.argv[2]) if len(sys.argv) > 2 else 32
    prompt = sys.argv[3] if len(sys.argv) > 3 else "What is 2+2? Answer with a single number."

    config = model_dir / "config.json"
    if not config.is_file():
        print(f"missing {config}")
        return 1

    llm = Llm(_native.create(str(config)))
    started = time.time()
    llm.load()
    print(f"load took {time.time() - started:.2f} s")

    # set_config after load(): values applied before load are overwritten by the model config.
    llm.set_config(
        '{"thread_num":4,"backend_type":"cpu","precision":"low","memory":"low",'
        f'"max_new_tokens":{max_new_tokens}}}'
    )

    started = time.time()
    answer = llm.response(prompt)
    elapsed = time.time() - started
    ctx = llm.context() if callable(getattr(llm, "context", None)) else {}
    print(f"answer: {answer!r}")
    print(f"elapsed: {elapsed:.2f} s")
    print(f"context: {ctx}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
