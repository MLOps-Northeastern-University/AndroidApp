"""Writes the demo models used by the offline FakeServer.

Each model is a logistic regression, written straight into the TFLite flatbuffer format, so no TensorFlow is needed: MUL by the weights, SUM, ADD the bias, LOGISTIC.
Element-wise ops instead of FULLY_CONNECTED keep XNNPACK off its matrix kernels, which pick SME2 code on
emulators running on Apple silicon and crash there (SIGILL). The weights are made up for the demo; they
are not a medical model.

diabetes-spike-v1/v2: feature spec 2, the five inputs glucose_last, glucose_slope_30m, steps_60m, hr_avg_60m,
minutes_since_meal. parkinsons-risk-demo-v1/v2: feature spec 3, MLModel's seven single-wrist features over the
last hour (move_mean, move_std, move_p95, still_fraction, tremor_mean, tremor_p95, tremor_ratio). MLModel has no
single-wrist model to export yet; these stand in so the rollout, checks, and rollback run on a Parkinson's plan.

Usage:  python tools/make_demo_models.py      (needs: pip install flatbuffers ai-edge-litert numpy)
Prints each file's sha256 and the outputs for the test cases, checked with the LiteRT interpreter.
"""
import hashlib
import json
import os
import struct

import flatbuffers

OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "demo", "models")

# model_id: (weights, bias, output name, feature spec)
MODELS = {
    "diabetes-spike-v1": ([0.015, 0.5, -0.000124, 0.01, -0.006], -3.270, "spike_risk_2h", 2),
    "diabetes-spike-v2": ([0.016, 0.55, -0.0004, 0.01, -0.006], -3.380, "spike_risk_2h", 2),
    "parkinsons-risk-demo-v1": ([-8.0, 0.0, 0.0, 1.5, 20.0, 10.0, 3.0], -2.5, "off_risk", 3),
    "parkinsons-risk-demo-v2": ([-8.0, 0.0, 0.0, 1.2, 22.0, 10.0, 3.0], -2.6, "off_risk", 3),
}
TEST_INPUTS = {
    2: [[182, 1.8, 120, 82, 45], [104, -0.2, 900, 74, 210]],
    3: [[0.03, 0.03, 0.08, 0.6, 0.08, 0.12, 1.2], [0.07, 0.06, 0.17, 0.12, 0.011, 0.014, 0.157]],
}

ADD, LOGISTIC, MUL, SUM = 0, 14, 18, 74
OPTIONS_ADD, OPTIONS_MUL, OPTIONS_REDUCER = 11, 21, 27
FLOAT32, INT32 = 0, 2


def vector_of_offsets(b, offsets):
    b.StartVector(4, len(offsets), 4)
    for o in reversed(offsets):
        b.PrependUOffsetTRelative(o)
    return b.EndVector()


def vector_of_ints(b, values):
    b.StartVector(4, len(values), 4)
    for v in reversed(values):
        b.PrependInt32(v)
    return b.EndVector()


def buffer(b, data):
    if data is None:
        b.StartObject(3)
        return b.EndObject()
    b.StartVector(1, len(data), 16)
    for x in reversed(data):
        b.PrependByte(x)
    vec = b.EndVector()
    b.StartObject(3)
    b.PrependUOffsetTRelativeSlot(0, vec, 0)
    return b.EndObject()


def tensor(b, shape, buffer_index, name, kind=FLOAT32):
    n = b.CreateString(name)
    s = vector_of_ints(b, shape)
    b.StartObject(8)
    b.PrependUOffsetTRelativeSlot(0, s, 0)
    b.PrependInt8Slot(1, kind, 0)
    b.PrependUint32Slot(2, buffer_index, 0)
    b.PrependUOffsetTRelativeSlot(3, n, 0)
    return b.EndObject()


def op_code(b, code):
    b.StartObject(4)
    b.PrependInt8Slot(0, code, 0)
    b.PrependInt32Slot(2, 1, 1)
    b.PrependInt32Slot(3, code, 0)
    return b.EndObject()


def options(b, fields, bools=()):
    b.StartObject(fields)
    for slot in bools:
        b.PrependBoolSlot(slot, True, False)
    return b.EndObject()


def operator(b, opcode_index, inputs, outputs, options_type=0, opts=None):
    i = vector_of_ints(b, inputs)
    o = vector_of_ints(b, outputs)
    b.StartObject(6)
    b.PrependUint32Slot(0, opcode_index, 0)
    b.PrependUOffsetTRelativeSlot(1, i, 0)
    b.PrependUOffsetTRelativeSlot(2, o, 0)
    if opts is not None:
        b.PrependUint8Slot(3, options_type, 0)
        b.PrependUOffsetTRelativeSlot(4, opts, 0)
    return b.EndObject()


def tensor_map(b, name, index):
    n = b.CreateString(name)
    b.StartObject(2)
    b.PrependUOffsetTRelativeSlot(0, n, 0)
    b.PrependUint32Slot(1, index, 0)
    return b.EndObject()


def build(weights, bias, output="spike_risk_2h", spec=2):
    n = len(weights)
    b = flatbuffers.Builder(1024)
    floats = lambda xs: struct.pack("<%df" % len(xs), *xs)
    buffers = [buffer(b, None), buffer(b, None), buffer(b, floats(weights)), buffer(b, None),
               buffer(b, struct.pack("<i", 1)), buffer(b, None), buffer(b, floats([bias])), buffer(b, None),
               buffer(b, None)]
    tensors = [tensor(b, [1, n], 1, "inputs"), tensor(b, [1, n], 2, "weights"), tensor(b, [1, n], 3, "weighted"),
               tensor(b, [1], 4, "axis", INT32), tensor(b, [1, 1], 5, "sum"), tensor(b, [1, 1], 6, "bias"),
               tensor(b, [1, 1], 7, "logit"), tensor(b, [1, 1], 8, output)]
    ops = [operator(b, 0, [0, 1], [2], OPTIONS_MUL, options(b, 1)),
           operator(b, 1, [2, 3], [4], OPTIONS_REDUCER, options(b, 1, bools=(0,))),   # keep_dims
           operator(b, 2, [4, 5], [6], OPTIONS_ADD, options(b, 2)),
           operator(b, 3, [6], [7])]
    sg_name = b.CreateString("main")
    t_vec, in_vec, out_vec, op_vec = (vector_of_offsets(b, tensors), vector_of_ints(b, [0]),
                                      vector_of_ints(b, [7]), vector_of_offsets(b, ops))
    b.StartObject(5)
    b.PrependUOffsetTRelativeSlot(0, t_vec, 0)
    b.PrependUOffsetTRelativeSlot(1, in_vec, 0)
    b.PrependUOffsetTRelativeSlot(2, out_vec, 0)
    b.PrependUOffsetTRelativeSlot(3, op_vec, 0)
    b.PrependUOffsetTRelativeSlot(4, sg_name, 0)
    sg = b.EndObject()
    sig_in = vector_of_offsets(b, [tensor_map(b, "inputs", 0)])
    sig_out = vector_of_offsets(b, [tensor_map(b, output, 7)])
    key = b.CreateString("serving_default")
    b.StartObject(5)
    b.PrependUOffsetTRelativeSlot(0, sig_in, 0)
    b.PrependUOffsetTRelativeSlot(1, sig_out, 0)
    b.PrependUOffsetTRelativeSlot(2, key, 0)
    b.PrependUint32Slot(4, 0, 0)
    sig = b.EndObject()
    codes = vector_of_offsets(b, [op_code(b, MUL), op_code(b, SUM), op_code(b, ADD), op_code(b, LOGISTIC)])
    subgraphs = vector_of_offsets(b, [sg])
    bufs = vector_of_offsets(b, buffers)
    sigs = vector_of_offsets(b, [sig])
    desc = b.CreateString("CareLoop demo: logistic regression, feature spec %d. Not a medical model." % spec)
    b.StartObject(8)
    b.PrependUint32Slot(0, 3, 0)
    b.PrependUOffsetTRelativeSlot(1, codes, 0)
    b.PrependUOffsetTRelativeSlot(2, subgraphs, 0)
    b.PrependUOffsetTRelativeSlot(3, desc, 0)
    b.PrependUOffsetTRelativeSlot(4, bufs, 0)
    b.PrependUOffsetTRelativeSlot(7, sigs, 0)
    model = b.EndObject()
    b.Finish(model, file_identifier=b"TFL3")
    return bytes(b.Output())


def check(data, inputs):
    import numpy as np
    from ai_edge_litert.interpreter import Interpreter
    it = Interpreter(model_content=data)
    it.allocate_tensors()
    i, o = it.get_input_details()[0]["index"], it.get_output_details()[0]["index"]
    out = []
    for x in inputs:
        it.set_tensor(i, np.array([x], dtype=np.float32))
        it.invoke()
        out.append(round(float(it.get_tensor(o)[0][0]), 4))
    return out


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    summary = {}
    for model_id, (w, bias, output, spec) in MODELS.items():
        data = build(w, bias, output, spec)
        with open(os.path.join(OUT, model_id + ".tflite"), "wb") as f:
            f.write(data)
        summary[model_id] = {"sha256": hashlib.sha256(data).hexdigest(), "size_bytes": len(data),
                             "expected": check(data, TEST_INPUTS[spec])}
    print(json.dumps(summary, indent=2))
