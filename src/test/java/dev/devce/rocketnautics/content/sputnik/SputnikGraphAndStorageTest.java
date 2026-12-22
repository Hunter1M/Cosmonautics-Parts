package dev.devce.rocketnautics.content.sputnik;

import dev.devce.rocketnautics.content.sputnik.comms.SputnikCommsManager;
import dev.devce.rocketnautics.content.sputnik.model.SputnikGraph;
import dev.devce.rocketnautics.content.sputnik.model.SputnikNode;
import dev.devce.rocketnautics.content.sputnik.node.NodeExecutionContext;
import dev.devce.rocketnautics.content.sputnik.node.SputnikNodeRegistry;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SputnikGraphAndStorageTest {

    @Test
    void clampsNonFiniteAndOutOfBoundsViewTransforms() {
        SputnikGraph g = new SputnikGraph();
        g.setZoom(Float.NaN);
        assertEquals(1.0f, g.getZoom());
        g.setZoom(999.0f);
        assertEquals(2.5f, g.getZoom());
        g.setZoom(0.001f);
        assertTrue(g.getZoom() > 0.05f);

        g.setPanX(Float.POSITIVE_INFINITY);
        assertEquals(0.0f, g.getPanX());
        g.setPanY(Float.NEGATIVE_INFINITY);
        assertEquals(0.0f, g.getPanY());
    }

    @Test
    void validatesLinksAndRejectsSelfOrInvalidPins() {
        SputnikGraph g = new SputnikGraph();
        SputnikNode num = new SputnikNode(g.allocateNodeId(), "constant_number", 0, 0);
        SputnikNode disp = new SputnikNode(g.allocateNodeId(), "display", 100, 0);
        g.addNode(num);
        g.addNode(disp);

        g.addLink(num.getId(), "val", num.getId(), "val");
        g.addLink(num.getId(), "missing", disp.getId(), "in");
        g.addLink(disp.getId(), "in", num.getId(), "val");
        assertEquals(0, g.getLinks().size());
        g.addLink(num.getId(), "val", disp.getId(), "in");
        assertEquals(1, g.getLinks().size());
    }

    @Test
    void nextNodeIdAccessorIsReadOnly() {
        SputnikGraph g = SputnikGraph.createDefault();
        int before = g.getNextNodeId();
        assertEquals(before, g.getNextNodeId());
        int allocated = g.allocateNodeId();
        assertEquals(before, allocated);
        assertEquals(before + 1, g.getNextNodeId());
    }

    @Test
    void commsChannelsAreScopedByDimension() {
        SputnikCommsManager.clear();
        SputnikCommsManager.send("minecraft:overworld", 1, 7, 42.0, 100L);
        assertNull(SputnikCommsManager.receive("ad_astra:moon", 2, 7, 100L));
        var pkt = SputnikCommsManager.receive("minecraft:overworld", 2, 7, 101L);
        assertNotNull(pkt);
        assertEquals(42.0, pkt.data);
        assertNull(SputnikCommsManager.receive("minecraft:overworld", 1, 7, 101L));
        assertNull(SputnikCommsManager.receive("minecraft:overworld", 2, 7, 110L));
        SputnikCommsManager.clear();
    }

    @Test
    void expandedMathAndControlNodesExecuteCorrectly() {
        // Clamp
        SputnikNode clamp = new SputnikNode(1, "math_clamp", 0, 0);
        Map<String, Object> out = new HashMap<>();
        SputnikNodeRegistry.get("math_clamp").execute(clamp, new NodeExecutionContext(null, Map.of("val", 15.0, "min", 0.0, "max", 10.0), out));
        assertEquals(10.0, (Double) out.get("out"), 1e-6);

        // Remap
        SputnikNode remap = new SputnikNode(2, "math_remap", 0, 0);
        out.clear();
        SputnikNodeRegistry.get("math_remap").execute(remap, new NodeExecutionContext(null,
                Map.of("val", 50.0, "in_min", 0.0, "in_max", 100.0, "out_min", -1.0, "out_max", 1.0), out));
        assertEquals(0.0, (Double) out.get("out"), 1e-6);

        // Abs
        SputnikNode abs = new SputnikNode(3, "math_abs", 0, 0);
        out.clear();
        SputnikNodeRegistry.get("math_abs").execute(abs, new NodeExecutionContext(null, Map.of("val", -42.5), out));
        assertEquals(42.5, (Double) out.get("out"), 1e-6);

        // PID Controller
        SputnikNode pid = new SputnikNode(4, "logic_pid", 0, 0);
        out.clear();
        SputnikNodeRegistry.get("logic_pid").execute(pid, new NodeExecutionContext(null,
                Map.of("setpoint", 100.0, "measured", 80.0, "kp", 2.0, "ki", 1.0, "kd", 0.0), out));
        // error=20, integral=20*0.05=1.0 -> out = 40 + 1 = 41
        assertEquals(41.0, (Double) out.get("out"), 1e-6);

        // SR Latch
        SputnikNode latch = new SputnikNode(5, "logic_latch", 0, 0);
        out.clear();
        SputnikNodeRegistry.get("logic_latch").execute(latch, new NodeExecutionContext(null, Map.of("set", true, "reset", false), out));
        assertEquals(true, out.get("out"));
        out.clear();
        SputnikNodeRegistry.get("logic_latch").execute(latch, new NodeExecutionContext(null, Map.of("set", false, "reset", false), out));
        assertEquals(true, out.get("out"));
        out.clear();
        SputnikNodeRegistry.get("logic_latch").execute(latch, new NodeExecutionContext(null, Map.of("set", false, "reset", true), out));
        assertEquals(false, out.get("out"));

        // Rising Edge
        SputnikNode edge = new SputnikNode(6, "logic_edge", 0, 0);
        out.clear();
        SputnikNodeRegistry.get("logic_edge").execute(edge, new NodeExecutionContext(null, Map.of("in", true), out));
        assertEquals(true, out.get("pulse"));
        out.clear();
        SputnikNodeRegistry.get("logic_edge").execute(edge, new NodeExecutionContext(null, Map.of("in", true), out));
        assertEquals(false, out.get("pulse"));

        // Timer (0.1s = 2 ticks)
        SputnikNode timer = new SputnikNode(7, "logic_timer", 0, 0);
        out.clear();
        SputnikNodeRegistry.get("logic_timer").execute(timer, new NodeExecutionContext(null, Map.of("start", true, "duration", 0.1, "reset", false), out));
        assertEquals(false, out.get("done"));
        out.clear();
        SputnikNodeRegistry.get("logic_timer").execute(timer, new NodeExecutionContext(null, Map.of("start", false, "duration", 0.1, "reset", false), out));
        assertEquals(true, out.get("done"));
    }

    @Test
    void statefulNodesPersistInternalStateAcrossGraphEvaluateTicks() {
        // Regression for H-43: SputnikGraph.evaluate() clears runtimeValues each tick,
        // so PID/Timer/Latch/Edge must keep internal state outside runtimeValues.
        SputnikGraph g = new SputnikGraph();

        SputnikNode setpoint = new SputnikNode(g.allocateNodeId(), "constant_number", 0, 0);
        setpoint.setCustomNumber(100.0);
        SputnikNode measured = new SputnikNode(g.allocateNodeId(), "constant_number", 0, 20);
        measured.setCustomNumber(80.0);
        SputnikNode kp = new SputnikNode(g.allocateNodeId(), "constant_number", 0, 40);
        kp.setCustomNumber(2.0);
        SputnikNode ki = new SputnikNode(g.allocateNodeId(), "constant_number", 0, 60);
        ki.setCustomNumber(1.0);
        SputnikNode kd = new SputnikNode(g.allocateNodeId(), "constant_number", 0, 80);
        kd.setCustomNumber(0.0);
        SputnikNode pid = new SputnikNode(g.allocateNodeId(), "logic_pid", 100, 0);

        SputnikNode setBool = new SputnikNode(g.allocateNodeId(), "constant_boolean", 0, 120);
        setBool.setCustomNumber(1.0);
        SputnikNode resetBool = new SputnikNode(g.allocateNodeId(), "constant_boolean", 0, 140);
        resetBool.setCustomNumber(0.0);
        SputnikNode latch = new SputnikNode(g.allocateNodeId(), "logic_latch", 100, 120);
        SputnikNode edge = new SputnikNode(g.allocateNodeId(), "logic_edge", 100, 160);

        SputnikNode dur = new SputnikNode(g.allocateNodeId(), "constant_number", 0, 200);
        dur.setCustomNumber(0.1); // 2 ticks
        SputnikNode timer = new SputnikNode(g.allocateNodeId(), "logic_timer", 100, 200);

        for (SputnikNode n : new SputnikNode[]{setpoint, measured, kp, ki, kd, pid, setBool, resetBool, latch, edge, dur, timer}) {
            g.addNode(n);
        }
        g.addLink(setpoint.getId(), "val", pid.getId(), "setpoint");
        g.addLink(measured.getId(), "val", pid.getId(), "measured");
        g.addLink(kp.getId(), "val", pid.getId(), "kp");
        g.addLink(ki.getId(), "val", pid.getId(), "ki");
        g.addLink(kd.getId(), "val", pid.getId(), "kd");

        g.addLink(setBool.getId(), "val", latch.getId(), "set");
        g.addLink(resetBool.getId(), "val", latch.getId(), "reset");
        g.addLink(setBool.getId(), "val", edge.getId(), "in");

        g.addLink(setBool.getId(), "val", timer.getId(), "start");
        g.addLink(dur.getId(), "val", timer.getId(), "duration");
        g.addLink(resetBool.getId(), "val", timer.getId(), "reset");

        // Tick 1: PID integral = 1.0 -> 41.0; latch latched true; edge pulses true; timer started (1/2)
        g.evaluate(null);
        assertEquals(41.0, (Double) pid.getRuntimeValues().get("out"), 1e-6);
        assertEquals(true, latch.getRuntimeValues().get("out"));
        assertEquals(true, edge.getRuntimeValues().get("pulse"));
        assertEquals(false, timer.getRuntimeValues().get("done"));

        // Tick 2: drop setBool to false for latch/timer; PID integral accumulates to 2.0 -> 42.0;
        // latch stays true; timer completes (2/2)
        setBool.setCustomNumber(0.0);
        g.evaluate(null);
        assertEquals(42.0, (Double) pid.getRuntimeValues().get("out"), 1e-6);
        assertEquals(true, latch.getRuntimeValues().get("out"));
        assertEquals(false, edge.getRuntimeValues().get("pulse"));
        assertEquals(true, timer.getRuntimeValues().get("done"));

        // Tick 3: sustained high on edge should pulse once then go false on tick 4
        setBool.setCustomNumber(1.0);
        resetBool.setCustomNumber(1.0);
        g.evaluate(null);
        assertEquals(false, latch.getRuntimeValues().get("out"));
        assertEquals(true, edge.getRuntimeValues().get("pulse"));

        g.evaluate(null);
        assertEquals(false, edge.getRuntimeValues().get("pulse"));
    }

    @Test
    void rejectsIncompatiblePinTypesButAllowsDisplayAndBoolNumber() {
        SputnikGraph g = new SputnikGraph();
        SputnikNode str = new SputnikNode(g.allocateNodeId(), "constant_string", 0, 0);
        SputnikNode boolNode = new SputnikNode(g.allocateNodeId(), "constant_boolean", 0, 20);
        SputnikNode add = new SputnikNode(g.allocateNodeId(), "math_add", 100, 0);
        SputnikNode disp = new SputnikNode(g.allocateNodeId(), "display", 100, 40);
        g.addNode(str);
        g.addNode(boolNode);
        g.addNode(add);
        g.addNode(disp);

        // STRING -> NUMBER is rejected
        g.addLink(str.getId(), "val", add.getId(), "a");
        assertEquals(0, g.getLinks().size());

        // STRING -> display is allowed
        g.addLink(str.getId(), "val", disp.getId(), "in");
        assertEquals(1, g.getLinks().size());

        // BOOLEAN -> NUMBER is allowed
        g.addLink(boolNode.getId(), "val", add.getId(), "a");
        assertEquals(2, g.getLinks().size());
    }

    @Test
    void commsSupportsConcurrentSendersOnSameChannelAndRejectsInvalidIds() {
        SputnikCommsManager.clear();
        SputnikCommsManager.send("minecraft:overworld", 0, 5, 99.0, 100L);
        assertNull(SputnikCommsManager.receive("minecraft:overworld", 2, 5, 100L));

        SputnikCommsManager.send("minecraft:overworld", 1, 5, 11.0, 100L);
        SputnikCommsManager.send("minecraft:overworld", 2, 5, 22.0, 100L);

        // Sender 1 receives sender 2's packet; sender 2 receives sender 1's packet (no clobbering)
        var for1 = SputnikCommsManager.receive("minecraft:overworld", 1, 5, 101L);
        var for2 = SputnikCommsManager.receive("minecraft:overworld", 2, 5, 101L);
        assertNotNull(for1);
        assertNotNull(for2);
        assertEquals(2, for1.senderSputnikId);
        assertEquals(22.0, for1.data);
        assertEquals(1, for2.senderSputnikId);
        assertEquals(11.0, for2.data);
        SputnikCommsManager.clear();
    }

    @Test
    void nodeExecutionContextSanitizesNonFiniteNumbersAndCommsPeekRespectsTtl() {
        Map<String, Object> out = new HashMap<>();
        NodeExecutionContext ctx = new NodeExecutionContext(null,
                Map.of("nan", Double.NaN, "inf", Double.POSITIVE_INFINITY, "ok", 7.5), out);

        assertEquals(1.25, ctx.getNumberInput("nan", 1.25), 1e-6);
        assertEquals(-2.0, ctx.getNumberInput("inf", -2.0), 1e-6);
        assertEquals(7.5, ctx.getNumberInput("ok", 0.0), 1e-6);

        ctx.setOutput("a", Double.NaN);
        ctx.setOutput("b", Double.NEGATIVE_INFINITY);
        ctx.setOutput("c", Float.NaN);
        assertEquals(0.0, (Double) out.get("a"), 1e-6);
        assertEquals(0.0, (Double) out.get("b"), 1e-6);
        assertEquals(0.0f, (Float) out.get("c"), 1e-6);

        SputnikCommsManager.clear();
        SputnikCommsManager.send("minecraft:overworld", 4, 9, 123.0, 200L);
        assertNotNull(SputnikCommsManager.peek("minecraft:overworld", 9, 202L));
        assertNull(SputnikCommsManager.peek("ad_astra:mars", 9, 202L));
        assertNull(SputnikCommsManager.peek("minecraft:overworld", 9, 210L));
        SputnikCommsManager.clear();
    }

    @Test
    void cyclicGraphEvaluatesDeterministicallyWithoutThrowing() {
        SputnikGraph g = new SputnikGraph();
        SputnikNode add1 = new SputnikNode(g.allocateNodeId(), "math_add", 0, 0);
        SputnikNode add2 = new SputnikNode(g.allocateNodeId(), "math_add", 100, 0);
        g.addNode(add1);
        g.addNode(add2);
        g.addLink(add1.getId(), "out", add2.getId(), "a");
        g.addLink(add2.getId(), "out", add1.getId(), "a");

        assertDoesNotThrow(() -> g.evaluate(null));
        assertTrue(add1.getRuntimeValues().containsKey("out"));
        assertTrue(add2.getRuntimeValues().containsKey("out"));
    }
}
