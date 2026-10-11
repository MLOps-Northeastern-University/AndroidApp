package com.careloop.patient.model;

import com.google.ai.edge.litert.Accelerator;
import com.google.ai.edge.litert.CompiledModel;
import com.google.ai.edge.litert.LiteRtException;
import com.google.ai.edge.litert.TensorBuffer;
import com.careloop.patient.core.model.ModelChecks;

import java.io.File;
import java.util.List;

/** One .tflite file loaded with LiteRT's CompiledModel on the CPU. Not thread-safe: callers hold ModelRuntime's lock. */
final class LiteRtRunner implements ModelChecks.Runner, AutoCloseable {
    private final CompiledModel model;
    private final List<TensorBuffer> inputs;
    private final List<TensorBuffer> outputs;

    LiteRtRunner(File file) throws LiteRtException {
        model = CompiledModel.create(file.getAbsolutePath(), new CompiledModel.Options(Accelerator.CPU));
        inputs = model.createInputBuffers();
        outputs = model.createOutputBuffers();
    }

    @Override
    public float[] run(float[] in) throws LiteRtException {
        inputs.get(0).writeFloat(in);
        model.run(inputs, outputs);
        return outputs.get(0).readFloat();
    }

    @Override
    public void close() {
        for (TensorBuffer b : inputs) b.close();
        for (TensorBuffer b : outputs) b.close();
        model.close();
    }
}
