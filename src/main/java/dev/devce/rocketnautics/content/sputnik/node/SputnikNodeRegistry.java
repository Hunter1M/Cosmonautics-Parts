package dev.devce.rocketnautics.content.sputnik.node;

import dev.devce.rocketnautics.api.peripherals.IPeripheral;
import dev.devce.rocketnautics.api.peripherals.PeripheralRegistry;
import dev.devce.rocketnautics.content.blocks.gyrodyne.GyrodyneMode;
import dev.devce.rocketnautics.content.sputnik.model.PinType;
import dev.devce.rocketnautics.content.sputnik.model.SputnikNode;
import dev.devce.rocketnautics.content.sputnik.model.SputnikPin;
import imgui.ImColor;

import java.util.*;

public final class SputnikNodeRegistry {
    private static final Map<String, INodeHandler> REGISTRY = new LinkedHashMap<>();
    private static final Map<String, List<INodeHandler>> BY_CATEGORY = new LinkedHashMap<>();

    static {
        register(new ConstantNumberHandler());
        register(new ConstantStringHandler());
        register(new ConstantBooleanHandler());

        register(new MathAddHandler());
        register(new MathSubtractHandler());
        register(new MathMultiplyHandler());
        register(new MathDivideHandler());
        register(new MathClampHandler());
        register(new MathRemapHandler());
        register(new MathAbsHandler());

        register(new LogicCompareHandler());
        register(new LogicAndHandler());
        register(new LogicOrHandler());
        register(new LogicNotHandler());
        register(new LogicPidHandler());
        register(new LogicTimerHandler());
        register(new LogicLatchHandler());
        register(new LogicEdgeHandler());

        register(new SensorAltitudeHandler());
        register(new SensorVelocityHandler());
        register(new SensorAttitudeHandler());
        register(new SensorEnvironmentHandler());
        register(new SensorTransitHandler());
        register(new SensorShipResourcesHandler());

        register(new DisplayHandler("display", "Display", ImColor.rgb(40, 140, 110)));
        register(new DisplayHandler("display_bridge", "Display Bridge", ImColor.rgb(168, 72, 72)));
        register(new SputnikLinkHandler());
        register(new SatelliteCommsHandler());

        register(new EngineIgnitionHandler());
        register(new EngineThrustHandler());
        register(new EngineVectorHandler());
        register(new GyrodyneControlHandler());
    }

    public static void register(INodeHandler handler) {
        REGISTRY.put(handler.getTypeId(), handler);
        BY_CATEGORY.computeIfAbsent(handler.getCategory(), k -> new ArrayList<>()).add(handler);
    }

    public static INodeHandler get(String typeId) {
        return REGISTRY.get(typeId);
    }

    public static Collection<INodeHandler> getAll() {
        return Collections.unmodifiableCollection(REGISTRY.values());
    }

    public static Map<String, List<INodeHandler>> getByCategory() {
        return Collections.unmodifiableMap(BY_CATEGORY);
    }

    private static class ConstantNumberHandler implements INodeHandler {
        public String getTypeId() { return "constant_number"; }
        public String getTitle() { return "Number"; }
        public String getCategory() { return "Constants"; }
        public int getHeaderColor() { return ImColor.rgb(43, 130, 150); }
        public List<SputnikPin> createInputs() { return List.of(); }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("val", "Number", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            ctx.setOutput("val", node.getCustomNumber());
        }
    }

    private static class ConstantStringHandler implements INodeHandler {
        public String getTypeId() { return "constant_string"; }
        public String getTitle() { return "String"; }
        public String getCategory() { return "Constants"; }
        public int getHeaderColor() { return ImColor.rgb(43, 130, 150); }
        public List<SputnikPin> createInputs() { return List.of(); }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("val", "String", PinType.STRING, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            ctx.setOutput("val", node.getCustomString());
        }
    }

    private static class ConstantBooleanHandler implements INodeHandler {
        public String getTypeId() { return "constant_boolean"; }
        public String getTitle() { return "Boolean"; }
        public String getCategory() { return "Constants"; }
        public int getHeaderColor() { return ImColor.rgb(43, 130, 150); }
        public List<SputnikPin> createInputs() { return List.of(); }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("val", "Bool", PinType.BOOLEAN, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            ctx.setOutput("val", node.getCustomNumber() > 0.5);
        }
    }

    private static class MathAddHandler implements INodeHandler {
        public String getTypeId() { return "math_add"; }
        public String getTitle() { return "Add"; }
        public String getCategory() { return "Math"; }
        public int getHeaderColor() { return ImColor.rgb(62, 142, 74); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("a", "A", PinType.NUMBER, true),
                    new SputnikPin("b", "B", PinType.NUMBER, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double a = ctx.getInputAsDouble("a", 0.0);
            double b = ctx.getInputAsDouble("b", 0.0);
            ctx.setOutput("out", a + b);
        }
    }

    private static class MathSubtractHandler implements INodeHandler {
        public String getTypeId() { return "math_subtract"; }
        public String getTitle() { return "Subtract"; }
        public String getCategory() { return "Math"; }
        public int getHeaderColor() { return ImColor.rgb(62, 142, 74); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("a", "A", PinType.NUMBER, true),
                    new SputnikPin("b", "B", PinType.NUMBER, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double a = ctx.getInputAsDouble("a", 0.0);
            double b = ctx.getInputAsDouble("b", 0.0);
            ctx.setOutput("out", a - b);
        }
    }

    private static class MathMultiplyHandler implements INodeHandler {
        public String getTypeId() { return "math_multiply"; }
        public String getTitle() { return "Multiply"; }
        public String getCategory() { return "Math"; }
        public int getHeaderColor() { return ImColor.rgb(62, 142, 74); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("a", "A", PinType.NUMBER, true),
                    new SputnikPin("b", "B", PinType.NUMBER, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double a = ctx.getInputAsDouble("a", 0.0);
            double b = ctx.getInputAsDouble("b", 0.0);
            ctx.setOutput("out", a * b);
        }
    }

    private static class MathDivideHandler implements INodeHandler {
        public String getTypeId() { return "math_divide"; }
        public String getTitle() { return "Divide"; }
        public String getCategory() { return "Math"; }
        public int getHeaderColor() { return ImColor.rgb(62, 142, 74); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("a", "A", PinType.NUMBER, true),
                    new SputnikPin("b", "B", PinType.NUMBER, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double a = ctx.getInputAsDouble("a", 0.0);
            double b = ctx.getInputAsDouble("b", 1.0);
            ctx.setOutput("out", Math.abs(b) > 1e-9 ? a / b : 0.0);
        }
    }

    private static class MathClampHandler implements INodeHandler {
        public String getTypeId() { return "math_clamp"; }
        public String getTitle() { return "Clamp"; }
        public String getCategory() { return "Math"; }
        public int getHeaderColor() { return ImColor.rgb(62, 142, 74); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("val", "Value", PinType.NUMBER, true),
                    new SputnikPin("min", "Min", PinType.NUMBER, true),
                    new SputnikPin("max", "Max", PinType.NUMBER, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double val = ctx.getInputAsDouble("val", 0.0);
            double min = ctx.getInputAsDouble("min", 0.0);
            double max = ctx.getInputAsDouble("max", 1.0);
            if (min > max) {
                double t = min;
                min = max;
                max = t;
            }
            ctx.setOutput("out", Math.max(min, Math.min(max, val)));
        }
    }

    private static class MathRemapHandler implements INodeHandler {
        public String getTypeId() { return "math_remap"; }
        public String getTitle() { return "Remap"; }
        public String getCategory() { return "Math"; }
        public int getHeaderColor() { return ImColor.rgb(62, 142, 74); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("val", "Value", PinType.NUMBER, true),
                    new SputnikPin("in_min", "In Min", PinType.NUMBER, true),
                    new SputnikPin("in_max", "In Max", PinType.NUMBER, true),
                    new SputnikPin("out_min", "Out Min", PinType.NUMBER, true),
                    new SputnikPin("out_max", "Out Max", PinType.NUMBER, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double val = ctx.getInputAsDouble("val", 0.0);
            double inMin = ctx.getInputAsDouble("in_min", 0.0);
            double inMax = ctx.getInputAsDouble("in_max", 1.0);
            double outMin = ctx.getInputAsDouble("out_min", 0.0);
            double outMax = ctx.getInputAsDouble("out_max", 1.0);
            double span = inMax - inMin;
            double t = Math.abs(span) > 1e-9 ? (val - inMin) / span : 0.0;
            ctx.setOutput("out", outMin + t * (outMax - outMin));
        }
    }

    private static class MathAbsHandler implements INodeHandler {
        public String getTypeId() { return "math_abs"; }
        public String getTitle() { return "Abs"; }
        public String getCategory() { return "Math"; }
        public int getHeaderColor() { return ImColor.rgb(62, 142, 74); }
        public List<SputnikPin> createInputs() {
            return List.of(new SputnikPin("val", "Value", PinType.NUMBER, true));
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            ctx.setOutput("out", Math.abs(ctx.getInputAsDouble("val", 0.0)));
        }
    }

    private static class LogicCompareHandler implements INodeHandler {
        public String getTypeId() { return "logic_compare"; }
        public String getTitle() { return "Compare"; }
        public String getCategory() { return "Logic"; }
        public int getHeaderColor() { return ImColor.rgb(180, 110, 45); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("a", "A", PinType.NUMBER, true),
                    new SputnikPin("b", "B", PinType.NUMBER, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("eq", "A == B", PinType.BOOLEAN, false),
                    new SputnikPin("gt", "A > B", PinType.BOOLEAN, false),
                    new SputnikPin("lt", "A < B", PinType.BOOLEAN, false)
            );
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double a = ctx.getInputAsDouble("a", 0.0);
            double b = ctx.getInputAsDouble("b", 0.0);
            ctx.setOutput("eq", Math.abs(a - b) < 1e-6);
            ctx.setOutput("gt", a > b);
            ctx.setOutput("lt", a < b);
        }
    }

    private static class LogicAndHandler implements INodeHandler {
        public String getTypeId() { return "logic_and"; }
        public String getTitle() { return "AND"; }
        public String getCategory() { return "Logic"; }
        public int getHeaderColor() { return ImColor.rgb(180, 110, 45); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("a", "A", PinType.BOOLEAN, true),
                    new SputnikPin("b", "B", PinType.BOOLEAN, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.BOOLEAN, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            boolean a = ctx.getInputAsBoolean("a", false);
            boolean b = ctx.getInputAsBoolean("b", false);
            ctx.setOutput("out", a && b);
        }
    }

    private static class LogicOrHandler implements INodeHandler {
        public String getTypeId() { return "logic_or"; }
        public String getTitle() { return "OR"; }
        public String getCategory() { return "Logic"; }
        public int getHeaderColor() { return ImColor.rgb(180, 110, 45); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("a", "A", PinType.BOOLEAN, true),
                    new SputnikPin("b", "B", PinType.BOOLEAN, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.BOOLEAN, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            boolean a = ctx.getInputAsBoolean("a", false);
            boolean b = ctx.getInputAsBoolean("b", false);
            ctx.setOutput("out", a || b);
        }
    }

    private static class LogicNotHandler implements INodeHandler {
        public String getTypeId() { return "logic_not"; }
        public String getTitle() { return "NOT"; }
        public String getCategory() { return "Logic"; }
        public int getHeaderColor() { return ImColor.rgb(180, 110, 45); }
        public List<SputnikPin> createInputs() {
            return List.of(new SputnikPin("in", "In", PinType.BOOLEAN, true));
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Result", PinType.BOOLEAN, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            boolean in = ctx.getInputAsBoolean("in", false);
            ctx.setOutput("out", !in);
        }
    }

    private static class LogicPidHandler implements INodeHandler {
        private static final double DT = 0.05; // 1 tick = 50ms
        private static final double MAX_INTEGRAL = 1000.0;

        public String getTypeId() { return "logic_pid"; }
        public String getTitle() { return "PID Controller"; }
        public String getCategory() { return "Logic"; }
        public int getHeaderColor() { return ImColor.rgb(180, 110, 45); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("setpoint", "Setpoint", PinType.NUMBER, true),
                    new SputnikPin("measured", "Measured", PinType.NUMBER, true),
                    new SputnikPin("kp", "kP", PinType.NUMBER, true),
                    new SputnikPin("ki", "kI", PinType.NUMBER, true),
                    new SputnikPin("kd", "kD", PinType.NUMBER, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "Output", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double setpoint = ctx.getInputAsDouble("setpoint", 0.0);
            double measured = ctx.getInputAsDouble("measured", 0.0);
            double kp = ctx.getInputAsDouble("kp", 1.0);
            double ki = ctx.getInputAsDouble("ki", 0.0);
            double kd = ctx.getInputAsDouble("kd", 0.0);

            Map<String, Object> state = node.getInternalState();
            double integral = state.get("pid_integral") instanceof Number n ? n.doubleValue() : 0.0;
            double prevError = state.get("pid_prev_error") instanceof Number n ? n.doubleValue() : 0.0;
            boolean hasPrev = Boolean.TRUE.equals(state.get("pid_init"));

            double error = setpoint - measured;
            integral = Math.max(-MAX_INTEGRAL, Math.min(MAX_INTEGRAL, integral + error * DT));
            double derivative = hasPrev ? (error - prevError) / DT : 0.0;

            state.put("pid_integral", integral);
            state.put("pid_prev_error", error);
            state.put("pid_init", Boolean.TRUE);

            double out = kp * error + ki * integral + kd * derivative;
            ctx.setOutput("out", Double.isFinite(out) ? out : 0.0);
        }
    }

    private static class LogicTimerHandler implements INodeHandler {
        private static final double DT = 0.05;

        public String getTypeId() { return "logic_timer"; }
        public String getTitle() { return "Timer"; }
        public String getCategory() { return "Logic"; }
        public int getHeaderColor() { return ImColor.rgb(180, 110, 45); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("start", "Start", PinType.BOOLEAN, true),
                    new SputnikPin("duration", "Seconds", PinType.NUMBER, true),
                    new SputnikPin("reset", "Reset", PinType.BOOLEAN, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("done", "Done", PinType.BOOLEAN, false),
                    new SputnikPin("remaining", "Remaining", PinType.NUMBER, false)
            );
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            boolean start = ctx.getInputAsBoolean("start", false);
            double duration = Math.max(0.0, ctx.getInputAsDouble("duration", 1.0));
            boolean reset = ctx.getInputAsBoolean("reset", false);

            Map<String, Object> state = node.getInternalState();
            double remaining = state.get("timer_rem") instanceof Number n ? n.doubleValue() : duration;
            boolean running = Boolean.TRUE.equals(state.get("timer_running"));
            boolean done = Boolean.TRUE.equals(state.get("timer_done"));

            if (reset) {
                remaining = duration;
                running = false;
                done = false;
            } else {
                if (start && !running && !done) {
                    remaining = duration;
                    running = true;
                }
                if (running) {
                    remaining = Math.max(0.0, remaining - DT);
                    if (remaining <= 0.0) {
                        running = false;
                        done = true;
                    }
                }
            }

            state.put("timer_rem", remaining);
            state.put("timer_running", running);
            state.put("timer_done", done);

            ctx.setOutput("done", done);
            ctx.setOutput("remaining", remaining);
        }
    }

    private static class LogicLatchHandler implements INodeHandler {
        public String getTypeId() { return "logic_latch"; }
        public String getTitle() { return "SR Latch"; }
        public String getCategory() { return "Logic"; }
        public int getHeaderColor() { return ImColor.rgb(180, 110, 45); }
        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("set", "Set", PinType.BOOLEAN, true),
                    new SputnikPin("reset", "Reset", PinType.BOOLEAN, true)
            );
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("out", "State", PinType.BOOLEAN, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            boolean set = ctx.getInputAsBoolean("set", false);
            boolean reset = ctx.getInputAsBoolean("reset", false);
            Map<String, Object> state = node.getInternalState();
            boolean current = Boolean.TRUE.equals(state.get("latch_state"));
            if (reset) {
                current = false;
            } else if (set) {
                current = true;
            }
            state.put("latch_state", current);
            ctx.setOutput("out", current);
        }
    }

    private static class LogicEdgeHandler implements INodeHandler {
        public String getTypeId() { return "logic_edge"; }
        public String getTitle() { return "Rising Edge"; }
        public String getCategory() { return "Logic"; }
        public int getHeaderColor() { return ImColor.rgb(180, 110, 45); }
        public List<SputnikPin> createInputs() {
            return List.of(new SputnikPin("in", "In", PinType.BOOLEAN, true));
        }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("pulse", "Pulse", PinType.BOOLEAN, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            boolean in = ctx.getInputAsBoolean("in", false);
            Map<String, Object> state = node.getInternalState();
            boolean prev = Boolean.TRUE.equals(state.get("edge_prev"));
            state.put("edge_prev", in);
            ctx.setOutput("pulse", in && !prev);
        }
    }

    private static class SensorAltitudeHandler implements INodeHandler {
        public String getTypeId() { return "sensor_altitude"; }
        public String getTitle() { return "Altitude"; }
        public String getCategory() { return "Sensors"; }
        public int getHeaderColor() { return ImColor.rgb(90, 70, 150); }
        public List<SputnikPin> createInputs() { return List.of(); }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("alt", "Altitude", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double alt = ctx.getBlockEntity() != null ? ctx.getBlockEntity().getAltitude() : 0.0;
            ctx.setOutput("alt", alt);
        }
    }

    private static class SensorVelocityHandler implements INodeHandler {
        public String getTypeId() { return "sensor_velocity"; }
        public String getTitle() { return "Velocity"; }
        public String getCategory() { return "Sensors"; }
        public int getHeaderColor() { return ImColor.rgb(90, 70, 150); }
        public List<SputnikPin> createInputs() { return List.of(); }
        public List<SputnikPin> createOutputs() {
            return List.of(new SputnikPin("spd", "Speed", PinType.NUMBER, false));
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            double spd = ctx.getBlockEntity() != null ? ctx.getBlockEntity().getVelocity() : 0.0;
            ctx.setOutput("spd", spd);
        }
    }

    private static class SensorAttitudeHandler implements INodeHandler {
        public String getTypeId() { return "sensor_attitude"; }
        public String getTitle() { return "Attitude"; }
        public String getCategory() { return "Sensors"; }
        public int getHeaderColor() { return ImColor.rgb(90, 70, 150); }
        public List<SputnikPin> createInputs() { return List.of(); }
        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("pitch", "Pitch", PinType.NUMBER, false),
                    new SputnikPin("yaw", "Yaw", PinType.NUMBER, false),
                    new SputnikPin("roll", "Roll", PinType.NUMBER, false),
                    new SputnikPin("x", "Dir X", PinType.NUMBER, false),
                    new SputnikPin("y", "Dir Y", PinType.NUMBER, false),
                    new SputnikPin("z", "Dir Z", PinType.NUMBER, false)
            );
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            if (ctx.getBlockEntity() != null) {
                var be = ctx.getBlockEntity();
                double pitch = be.getAttitudePitch();
                double yaw = be.getAttitudeYaw();
                double roll = be.getAttitudeRoll();
                var fwd = be.getForwardVector();

                ctx.setOutput("pitch", pitch);
                ctx.setOutput("yaw", yaw);
                ctx.setOutput("roll", roll);
                ctx.setOutput("x", fwd.x);
                ctx.setOutput("y", fwd.y);
                ctx.setOutput("z", fwd.z);
            } else {
                ctx.setOutput("pitch", 0.0);
                ctx.setOutput("yaw", 0.0);
                ctx.setOutput("roll", 0.0);
                ctx.setOutput("x", 0.0);
                ctx.setOutput("y", 0.0);
                ctx.setOutput("z", 1.0);
            }
        }
    }

    private static class SensorEnvironmentHandler implements INodeHandler {
        public String getTypeId() { return "sensor_environment"; }
        public String getTitle() { return "Environment"; }
        public String getCategory() { return "Sensors"; }
        public int getHeaderColor() { return ImColor.rgb(90, 70, 150); }
        public List<SputnikPin> createInputs() { return List.of(); }
        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("gravity", "Gravity", PinType.NUMBER, false),
                    new SputnikPin("temperature", "Temp C", PinType.NUMBER, false),
                    new SputnikPin("is_space", "In Space", PinType.BOOLEAN, false),
                    new SputnikPin("has_atmo", "Has Atmo", PinType.BOOLEAN, false),
                    new SputnikPin("breathable", "Breathable", PinType.BOOLEAN, false)
            );
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            var be = ctx.getBlockEntity();
            if (be != null) {
                ctx.setOutput("gravity", be.getGravityAcceleration());
                ctx.setOutput("temperature", (double) be.getTemperature());
                ctx.setOutput("is_space", be.isInDeepSpace());
                ctx.setOutput("has_atmo", be.hasAtmosphere());
                ctx.setOutput("breathable", be.isAtmosphereBreathable());
            } else {
                ctx.setOutput("gravity", 9.807);
                ctx.setOutput("temperature", 20.0);
                ctx.setOutput("is_space", false);
                ctx.setOutput("has_atmo", true);
                ctx.setOutput("breathable", true);
            }
        }
    }

    private static class SensorTransitHandler implements INodeHandler {
        public String getTypeId() { return "sensor_transit"; }
        public String getTitle() { return "Transit"; }
        public String getCategory() { return "Sensors"; }
        public int getHeaderColor() { return ImColor.rgb(90, 70, 150); }
        public List<SputnikPin> createInputs() { return List.of(); }
        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("tier", "Ship Tier", PinType.NUMBER, false),
                    new SputnikPin("progress", "Progress", PinType.NUMBER, false),
                    new SputnikPin("ready", "Ready", PinType.BOOLEAN, false),
                    new SputnikPin("cabin_sealed", "Sealed", PinType.BOOLEAN, false)
            );
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            var be = ctx.getBlockEntity();
            if (be != null) {
                ctx.setOutput("tier", (double) be.getTransitTier());
                ctx.setOutput("progress", be.getTransitProgress());
                ctx.setOutput("ready", be.isTransitReady());
                ctx.setOutput("cabin_sealed", be.isCabinSealed());
            } else {
                ctx.setOutput("tier", 0.0);
                ctx.setOutput("progress", 0.0);
                ctx.setOutput("ready", false);
                ctx.setOutput("cabin_sealed", false);
            }
        }
    }

    private static class SensorShipResourcesHandler implements INodeHandler {
        public String getTypeId() { return "sensor_ship_resources"; }
        public String getTitle() { return "Ship Resources"; }
        public String getCategory() { return "Sensors"; }
        public int getHeaderColor() { return ImColor.rgb(90, 70, 150); }
        public List<SputnikPin> createInputs() { return List.of(); }
        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("fuel_pct", "Fuel %", PinType.NUMBER, false),
                    new SputnikPin("energy_pct", "Energy %", PinType.NUMBER, false),
                    new SputnikPin("max_pressure", "Max Press", PinType.NUMBER, false)
            );
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            var be = ctx.getBlockEntity();
            if (be != null) {
                ctx.setOutput("fuel_pct", be.getShipFuelPercent() * 100.0);
                ctx.setOutput("energy_pct", be.getShipEnergyPercent() * 100.0);
                ctx.setOutput("max_pressure", be.getShipMaxTankPressure());
            } else {
                ctx.setOutput("fuel_pct", 0.0);
                ctx.setOutput("energy_pct", 0.0);
                ctx.setOutput("max_pressure", 0.0);
            }
        }
    }

    private static class DisplayHandler implements INodeHandler {
        private final String typeId;
        private final String title;
        private final int headerColor;

        public DisplayHandler(String typeId, String title, int headerColor) {
            this.typeId = typeId;
            this.title = title;
            this.headerColor = headerColor;
        }

        public String getTypeId() { return typeId; }
        public String getTitle() { return title; }
        public String getCategory() { return "Display"; }
        public int getHeaderColor() { return headerColor; }
        public List<SputnikPin> createInputs() {
            return List.of(new SputnikPin("in", "In", PinType.NUMBER, true));
        }
        public List<SputnikPin> createOutputs() { return List.of(); }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            Object val = ctx.getInput("in");
            String str;
            if (val == null) {
                str = "---";
            } else if (val instanceof Double d) {
                str = Double.isFinite(d) ? String.format(Locale.ROOT, "%.3f", d) : "0.000";
            } else if (val instanceof Float f) {
                str = Float.isFinite(f) ? String.format(Locale.ROOT, "%.3f", f) : "0.000";
            } else {
                str = val.toString();
            }
            ctx.setOutput("display_value", str);
        }
    }

    private static class SputnikLinkHandler implements INodeHandler {
        public String getTypeId() { return "sputnik_link"; }
        public String getTitle() { return "Sputnik Link"; }
        public String getCategory() { return "Wireless"; }
        public int getHeaderColor() { return ImColor.rgb(185, 115, 35); }
        public List<SputnikPin> createInputs() {
            return List.of(new SputnikPin("out", "Send", PinType.NUMBER, true));
        }
        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("in", "Received", PinType.NUMBER, false),
                    new SputnikPin("active", "Active", PinType.BOOLEAN, false)
            );
        }
        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            int linkId = (int) Math.round(node.getCustomNumber());
            if (linkId <= 0) {
                ctx.setOutput("in", 0.0);
                ctx.setOutput("active", false);
                return;
            }

            int sputnikId = 0;
            long gameTime = 0L;
            if (ctx.getBlockEntity() != null) {
                sputnikId = ctx.getBlockEntity().getSputnikId();
                if (ctx.getBlockEntity().getLevel() != null) {
                    gameTime = ctx.getBlockEntity().getLevel().getGameTime();
                }
            }

            Object outVal = ctx.getInput("out");
            int sendSignal = 0;
            if (outVal != null) {
                if (outVal instanceof Number n) {
                    sendSignal = n.intValue();
                } else if (outVal instanceof Boolean b) {
                    sendSignal = b ? 15 : 0;
                }
            }
            dev.devce.rocketnautics.content.blocks.sputnik_link.SputnikLinkManager.setTransmittedSignal(sputnikId, linkId, sendSignal, gameTime);

            boolean isReceiver = dev.devce.rocketnautics.content.blocks.sputnik_link.SputnikLinkManager.isReceiver(linkId);
            int feedback = isReceiver
                    ? dev.devce.rocketnautics.content.blocks.sputnik_link.SputnikLinkManager.getTransmittedSignal(linkId, gameTime)
                    : dev.devce.rocketnautics.content.blocks.sputnik_link.SputnikLinkManager.getReceivedSignal(linkId);
            ctx.setOutput("in", (double) feedback);
            ctx.setOutput("active", feedback > 0);
        }
    }

    private static class SatelliteCommsHandler implements INodeHandler {
        public String getTypeId() { return "satellite_comms"; }
        public String getTitle() { return "Satellite Comms"; }
        public String getCategory() { return "Wireless"; }
        public int getHeaderColor() { return ImColor.rgb(45, 115, 185); }

        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("ch", "Channel", PinType.NUMBER, true),
                    new SputnikPin("out", "Send", PinType.NUMBER, true)
            );
        }

        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("in", "Received", PinType.NUMBER, false),
                    new SputnikPin("from", "From ID", PinType.NUMBER, false),
                    new SputnikPin("active", "Active", PinType.BOOLEAN, false)
            );
        }

        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            int channel = (int) Math.round(node.getCustomNumber());
            Object chInput = ctx.getInput("ch");
            if (chInput instanceof Number n) {
                channel = n.intValue();
            }
            if (channel <= 0) {
                ctx.setOutput("in", 0.0);
                ctx.setOutput("from", 0.0);
                ctx.setOutput("active", false);
                return;
            }

            int sputnikId = 0;
            long gameTime = 0L;
            String dim = "minecraft:overworld";
            if (ctx.getBlockEntity() != null) {
                sputnikId = ctx.getBlockEntity().getSputnikId();
                if (ctx.getBlockEntity().getLevel() != null) {
                    gameTime = ctx.getBlockEntity().getLevel().getGameTime();
                    dim = ctx.getBlockEntity().getLevel().dimension().location().toString();
                }
            }

            // Receive before send so same-tick peers don't overwrite before reading
            var packet = dev.devce.rocketnautics.content.sputnik.comms.SputnikCommsManager.receive(dim, sputnikId, channel, gameTime);
            if (packet != null) {
                ctx.setOutput("in", packet.data);
                ctx.setOutput("from", (double) packet.senderSputnikId);
                ctx.setOutput("active", true);
            } else {
                ctx.setOutput("in", 0.0);
                ctx.setOutput("from", 0.0);
                ctx.setOutput("active", false);
            }

            Object outVal = ctx.getInput("out");
            if (outVal != null) {
                double sendVal = 0.0;
                if (outVal instanceof Number n) {
                    sendVal = n.doubleValue();
                } else if (outVal instanceof Boolean b) {
                    sendVal = b ? 1.0 : 0.0;
                }
                dev.devce.rocketnautics.content.sputnik.comms.SputnikCommsManager.send(dim, sputnikId, channel, sendVal, gameTime);
            }
        }
    }

    private static class EngineIgnitionHandler implements INodeHandler {
        public String getTypeId() { return "engine_ignition"; }
        public String getTitle() { return "Ignition Control"; }
        public String getCategory() { return "Actuators"; }
        public int getHeaderColor() { return ImColor.rgb(205, 75, 45); }

        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("id", "Engine ID", PinType.NUMBER, true),
                    new SputnikPin("ignite", "Ignite", PinType.BOOLEAN, true)
            );
        }

        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("active", "Active", PinType.BOOLEAN, false)
            );
        }

        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            int id = (int) Math.round(node.getCustomNumber());
            Object idIn = ctx.getInput("id");
            if (idIn instanceof Number n) {
                id = n.intValue();
            }
            if (id <= 0 || ctx.getBlockEntity() == null || ctx.getBlockEntity().getLevel() == null) {
                ctx.setOutput("active", false);
                return;
            }

            IPeripheral peripheral = SputnikPeripheralScope.find(ctx.getBlockEntity(), id);
            if (peripheral != null) {
                boolean ignite = ctx.getBooleanInput("ignite", false);
                peripheral.writeValue("ignition", ignite ? 1.0 : 0.0);
                ctx.setOutput("active", peripheral.readValue("active") > 0.5);
            } else {
                ctx.setOutput("active", false);
            }
        }
    }

    private static class EngineThrustHandler implements INodeHandler {
        public String getTypeId() { return "engine_thrust"; }
        public String getTitle() { return "Thrust Control"; }
        public String getCategory() { return "Actuators"; }
        public int getHeaderColor() { return ImColor.rgb(215, 135, 30); }

        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("id", "Engine ID", PinType.NUMBER, true),
                    new SputnikPin("thrust", "Throttle", PinType.NUMBER, true)
            );
        }

        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("current", "Current Thrust", PinType.NUMBER, false)
            );
        }

        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            int id = (int) Math.round(node.getCustomNumber());
            Object idIn = ctx.getInput("id");
            if (idIn instanceof Number n) {
                id = n.intValue();
            }
            if (id <= 0 || ctx.getBlockEntity() == null || ctx.getBlockEntity().getLevel() == null) {
                ctx.setOutput("current", 0.0);
                return;
            }

            IPeripheral peripheral = SputnikPeripheralScope.find(ctx.getBlockEntity(), id);
            if (peripheral != null) {
                double throttle = Math.max(0.0, Math.min(1.0, ctx.getNumberInput("thrust", 0.0)));
                peripheral.writeValue("throttle", throttle);
                ctx.setOutput("current", peripheral.readValue("thrust"));
            } else {
                ctx.setOutput("current", 0.0);
            }
        }
    }

    private static class EngineVectorHandler implements INodeHandler {
        public String getTypeId() { return "engine_vector"; }
        public String getTitle() { return "Vector Control"; }
        public String getCategory() { return "Actuators"; }
        public int getHeaderColor() { return ImColor.rgb(45, 125, 215); }

        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("id", "Engine ID", PinType.NUMBER, true),
                    new SputnikPin("pitch", "Pitch", PinType.NUMBER, true),
                    new SputnikPin("yaw", "Yaw", PinType.NUMBER, true)
            );
        }

        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("cur_pitch", "Cur Pitch", PinType.NUMBER, false),
                    new SputnikPin("cur_yaw", "Cur Yaw", PinType.NUMBER, false)
            );
        }

        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            int id = (int) Math.round(node.getCustomNumber());
            Object idIn = ctx.getInput("id");
            if (idIn instanceof Number n) {
                id = n.intValue();
            }
            if (id <= 0 || ctx.getBlockEntity() == null || ctx.getBlockEntity().getLevel() == null) {
                ctx.setOutput("cur_pitch", 0.0);
                ctx.setOutput("cur_yaw", 0.0);
                return;
            }

            IPeripheral peripheral = SputnikPeripheralScope.find(ctx.getBlockEntity(), id);
            if (peripheral != null) {
                double pitch = Math.max(-1.0, Math.min(1.0, ctx.getNumberInput("pitch", 0.0)));
                double yaw = Math.max(-1.0, Math.min(1.0, ctx.getNumberInput("yaw", 0.0)));
                peripheral.writeValues("gimbal", pitch, yaw);
                ctx.setOutput("cur_pitch", peripheral.readValue("pitch"));
                ctx.setOutput("cur_yaw", peripheral.readValue("yaw"));
            } else {
                ctx.setOutput("cur_pitch", 0.0);
                ctx.setOutput("cur_yaw", 0.0);
            }
        }
    }

    private static class GyrodyneControlHandler implements INodeHandler {
        public String getTypeId() { return "gyrodyne_control"; }
        public String getTitle() { return "Gyrodyne Control"; }
        public String getCategory() { return "Actuators"; }
        public int getHeaderColor() { return ImColor.rgb(125, 77, 35); }

        public List<SputnikPin> createInputs() {
            return List.of(
                    new SputnikPin("id", "Gyro ID", PinType.NUMBER, true),
                    new SputnikPin("mode", "Mode (0-10)", PinType.NUMBER, true),
                    new SputnikPin("active", "Enable / SAS", PinType.BOOLEAN, true)
            );
        }

        public List<SputnikPin> createOutputs() {
            return List.of(
                    new SputnikPin("cur_mode", "Cur Mode", PinType.NUMBER, false),
                    new SputnikPin("mode_name", "Mode Name", PinType.STRING, false),
                    new SputnikPin("active", "Is Active", PinType.BOOLEAN, false),
                    new SputnikPin("rotor_speed", "Rotor Speed", PinType.NUMBER, false),
                    new SputnikPin("tilt_x", "Tilt X", PinType.NUMBER, false),
                    new SputnikPin("tilt_z", "Tilt Z", PinType.NUMBER, false)
            );
        }

        public void execute(SputnikNode node, NodeExecutionContext ctx) {
            int id = (int) Math.round(node.getCustomNumber());
            Object idIn = ctx.getInput("id");
            if (idIn instanceof Number n) {
                id = n.intValue();
            }
            if (id <= 0 || ctx.getBlockEntity() == null || ctx.getBlockEntity().getLevel() == null) {
                ctx.setOutput("cur_mode", 0.0);
                ctx.setOutput("mode_name", "OFF");
                ctx.setOutput("active", false);
                ctx.setOutput("rotor_speed", 0.0);
                ctx.setOutput("tilt_x", 0.0);
                ctx.setOutput("tilt_z", 0.0);
                return;
            }

            IPeripheral peripheral = SputnikPeripheralScope.find(ctx.getBlockEntity(), id);
            if (peripheral != null) {
                Object modeIn = ctx.getInput("mode");
                if (modeIn instanceof Number num) {
                    int m = num.intValue();
                    if (m >= 0 && m < GyrodyneMode.values().length) {
                        peripheral.writeValue("mode", m);
                    }
                } else if (modeIn instanceof String str && !str.isEmpty()) {
                    for (GyrodyneMode gm : GyrodyneMode.values()) {
                        if (gm.getSerializedName().equalsIgnoreCase(str) || gm.name().equalsIgnoreCase(str)) {
                            peripheral.writeValue("mode", gm.ordinal());
                            break;
                        }
                    }
                }

                Object actIn = ctx.getInput("active");
                if (actIn instanceof Boolean b) {
                    if (!b) {
                        peripheral.writeValue("off", 1.0);
                    } else if (modeIn == null && peripheral.readValue("mode") == 0.0) {
                        peripheral.writeValue("sas", 1.0);
                    }
                } else if (actIn instanceof Number n) {
                    if (n.doubleValue() <= 0.0) {
                        peripheral.writeValue("off", 1.0);
                    } else if (modeIn == null && peripheral.readValue("mode") == 0.0) {
                        peripheral.writeValue("sas", 1.0);
                    }
                }

                int curModeOrd = (int) Math.round(peripheral.readValue("mode"));
                GyrodyneMode curMode = GyrodyneMode.fromIndex(curModeOrd);
                boolean isActive = peripheral.readValue("active") > 0.5;

                ctx.setOutput("cur_mode", (double) curModeOrd);
                ctx.setOutput("mode_name", curMode.name());
                ctx.setOutput("active", isActive);
                ctx.setOutput("rotor_speed", peripheral.readValue("rotorspeed"));
                ctx.setOutput("tilt_x", peripheral.readValue("tilt_x"));
                ctx.setOutput("tilt_z", peripheral.readValue("tilt_z"));
            } else {
                ctx.setOutput("cur_mode", 0.0);
                ctx.setOutput("mode_name", "OFF");
                ctx.setOutput("active", false);
                ctx.setOutput("rotor_speed", 0.0);
                ctx.setOutput("tilt_x", 0.0);
                ctx.setOutput("tilt_z", 0.0);
            }
        }
    }
}
