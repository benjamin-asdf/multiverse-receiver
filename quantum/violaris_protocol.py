"""Violaris' inter-branch message transfer (arXiv:2601.08102), minimal 6-qubit version.

Registers (paper ordering): Q measured qubit, R room label, F friend's memory of the outcome,
A friend's mind/lab workspace, M friend's message memory, P paper.

Toy dynamics V (acts on F, A, M), V|f>|0>|0> = |f>|gamma_f>|mu_f>:
  - the friend experiences the outcome: A <- f          (gamma_f = f)
  - the friend composes a message from that experience: M <- NOT A   (mu_0 = 1, mu_1 = 0)
Each friend writes a different message, so we can see which paper ends up where.

Runs: ideal statevector, ideal shots, noisy shots on a fake IBM backend, the same without the
branch swap (control), and an X-basis parity check that the two branches are still coherent.
Writes results JSON and a circuit SVG.  Usage: uv run python violaris_protocol.py <out-dir>
"""
import json
import sys
from pathlib import Path

from qiskit import QuantumCircuit, QuantumRegister, ClassicalRegister, transpile
from qiskit.quantum_info import Statevector
from qiskit_aer import AerSimulator
from qiskit_ibm_runtime.fake_provider import FakeTorino

NAMES = ["Q", "R", "F", "A", "M", "P"]
SHOTS = 8000
SEED = 20261208


def lab_dynamics():
    """V on (F, A, M): experience the outcome, then compose a message from it."""
    v = QuantumCircuit(3, name="V")
    f, a, m = 0, 1, 2
    v.cx(f, a)          ## A <- f
    v.x(a)
    v.cx(a, m)          ## M <- NOT A
    v.x(a)
    return v.to_gate(label="V")


def protocol(swap=True, basis="Z"):
    regs = [QuantumRegister(1, n) for n in NAMES]
    c = ClassicalRegister(6, "c")
    qc = QuantumCircuit(*regs, c)
    Q, R, F, A, M, P = range(6)
    V = lab_dynamics()
    qc.h(Q)                          ## |+>_Q
    qc.cx(Q, F)                      ## friend measures Q
    qc.cx(F, R)                      ## friend walks into room R = outcome
    qc.append(V, [F, A, M])          ## friend experiences and composes a message
    qc.cx(M, P)                      ## friend writes the message on paper
    qc.append(V.inverse(), [F, A, M])  ## Wigner uncomputes the experience
    qc.barrier()                     ## barriers in the control too, so V† V is not compiled away
    if swap:
        qc.x([Q, R, F])              ## partial branch swap U = X_Q X_R X_F
    qc.barrier()
    qc.append(V, [F, A, M])          ## Wigner recomputes the friend
    if basis == "X":
        qc.h(range(6))
    qc.measure(range(6), range(6))
    return qc


def decode(bitstring):
    """Qiskit strings are little-endian: char -1 is qubit 0."""
    bits = bitstring[::-1]
    return dict(zip(NAMES, (int(b) for b in bits)))


def branch_table(counts):
    """Per room: how often the paper holds the friend's own message vs the other friend's."""
    mu = {0: 1, 1: 0}
    out = {"own": 0, "other": 0, "inconsistent": 0, "total": 0}
    for s, n in counts.items():
        d = decode(s)
        out["total"] += n
        g = d["R"]
        consistent = d["Q"] == d["R"] == d["F"] == d["A"] == g and d["M"] == mu[g]
        if not consistent:
            out["inconsistent"] += n
        elif d["P"] == mu[g]:
            out["own"] += n
        elif d["P"] == mu[1 - g]:
            out["other"] += n
    return out


def parity(counts):
    """<X^6>: +1/-1 for a coherent two-branch superposition, 0 for a classical mixture."""
    tot = sum(counts.values())
    return sum((-1) ** s.count("1") * n for s, n in counts.items()) / tot


def run(backend, qc):
    t = transpile(qc, backend, optimization_level=3, seed_transpiler=SEED)
    res = backend.run(t, shots=SHOTS, seed_simulator=SEED).result()
    ops = t.count_ops()
    return res.get_counts(), {"depth": t.depth(), "two_qubit_gates": int(sum(v for k, v in ops.items() if k in ("cx", "cz", "ecr")))}


def main(out_dir):
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)

    sv = Statevector(protocol(swap=True).remove_final_measurements(inplace=False))
    amps = {k[::-1]: [round(v.real, 6), round(v.imag, 6)] for k, v in sv.to_dict().items() if abs(v) > 1e-9}

    ideal = AerSimulator()
    noisy = AerSimulator.from_backend(FakeTorino())
    results = {"statevector_QRFAMP": amps, "shots": SHOTS}
    for label, backend in [("ideal", ideal), ("noisy_fake_torino", noisy)]:
        swap_counts, swap_meta = run(backend, protocol(swap=True))
        ctrl_counts, ctrl_meta = run(backend, protocol(swap=False))
        x_counts, _ = run(backend, protocol(swap=True, basis="X"))
        results[label] = {
            "swap": branch_table(swap_counts),
            "no_swap_control": branch_table(ctrl_counts),
            "x_parity": parity(x_counts),
            "transpiled": swap_meta,
            "transpiled_control": ctrl_meta,
            "top_counts_QRFAMP": {decode_str: n for decode_str, n in
                                  sorted(((s[::-1], n) for s, n in swap_counts.items()), key=lambda x: -x[1])[:6]},
        }

    (out / "post2-results.json").write_text(json.dumps(results, indent=2))
    protocol(swap=True).draw("mpl", filename=str(out.parent / "assets" / "violaris-circuit.svg"), fold=-1,
                             style={"backgroundcolor": "#ffffff"})
    print(json.dumps(results, indent=2))


if __name__ == "__main__":
    main(sys.argv[1])
