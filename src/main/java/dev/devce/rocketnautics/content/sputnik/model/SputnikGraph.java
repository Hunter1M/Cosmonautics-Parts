package dev.devce.rocketnautics.content.sputnik.model;

import dev.devce.rocketnautics.content.blocks.SputnikBlockEntity;
import dev.devce.rocketnautics.content.sputnik.node.INodeHandler;
import dev.devce.rocketnautics.content.sputnik.node.NodeExecutionContext;
import dev.devce.rocketnautics.content.sputnik.node.SputnikNodeRegistry;

import java.util.*;

public class SputnikGraph {
    private final List<SputnikNode> nodes = new ArrayList<>();
    private final List<SputnikLink> links = new ArrayList<>();
    private int nextNodeId = 1;
    private float panX = 0.0f;
    private float panY = 0.0f;
    private float zoom = 1.0f;

    // Cached evaluation plan & reusable scratch maps (rebuilt only on topology changes)
    private List<SputnikNode> cachedTopologicalOrder = null;
    private Map<Integer, List<SputnikLink>> cachedOutgoing = null;
    private final Map<String, Object> evalPinValues = new HashMap<>();
    private final Map<String, Object> evalNodeInputs = new HashMap<>();
    private final Map<String, Object> evalNodeOutputs = new HashMap<>();

    private void invalidateTopologyCache() {
        cachedTopologicalOrder = null;
        cachedOutgoing = null;
    }

    public List<SputnikNode> getNodes() {
        return nodes;
    }

    public List<SputnikLink> getLinks() {
        return links;
    }

    public int getNextNodeId() {
        return nextNodeId;
    }

    public int allocateNodeId() {
        return nextNodeId++;
    }

    public void setNextNodeId(int id) {
        this.nextNodeId = id;
    }

    public float getPanX() {
        return panX;
    }

    public void setPanX(float panX) {
        this.panX = Float.isFinite(panX) ? panX : 0.0f;
    }

    public float getPanY() {
        return panY;
    }

    public void setPanY(float panY) {
        this.panY = Float.isFinite(panY) ? panY : 0.0f;
    }

    public float getZoom() {
        return zoom;
    }

    public void setZoom(float zoom) {
        this.zoom = (Float.isFinite(zoom) && zoom > 0.05f) ? Math.min(2.5f, zoom) : 1.0f;
    }

    public SputnikNode findNode(int id) {
        for (SputnikNode n : nodes) {
            if (n.getId() == id) return n;
        }
        return null;
    }

    public void addNode(SputnikNode node) {
        if (node.getId() >= nextNodeId) {
            nextNodeId = node.getId() + 1;
        }
        nodes.add(node);
        invalidateTopologyCache();
    }

    public void removeNode(int nodeId) {
        nodes.removeIf(n -> n.getId() == nodeId);
        links.removeIf(l -> l.getFromNodeId() == nodeId || l.getToNodeId() == nodeId);
        invalidateTopologyCache();
    }

    public void addLink(int fromNodeId, String fromPinId, int toNodeId, String toPinId) {
        if (fromNodeId == toNodeId || fromPinId == null || toPinId == null) return;
        SputnikNode from = findNode(fromNodeId);
        SputnikNode to = findNode(toNodeId);
        if (from == null || to == null) return;
        SputnikPin fromPin = null;
        for (SputnikPin p : from.getOutputs()) {
            if (fromPinId.equals(p.getId())) {
                fromPin = p;
                break;
            }
        }
        SputnikPin toPin = null;
        for (SputnikPin p : to.getInputs()) {
            if (toPinId.equals(p.getId())) {
                toPin = p;
                break;
            }
        }
        if (fromPin == null || toPin == null) return;
        if (!arePinTypesCompatible(fromPin.getType(), toPin.getType(), to.getTypeId())) return;
        removeLinksTo(toNodeId, toPinId);
        links.add(new SputnikLink(fromNodeId, fromPinId, toNodeId, toPinId));
        invalidateTopologyCache();
    }

    public static boolean arePinTypesCompatible(PinType fromType, PinType toType, String targetNodeTypeId) {
        if (fromType == null || toType == null) return false;
        if (fromType == toType) return true;
        if ("display".equals(targetNodeTypeId) || "display_bridge".equals(targetNodeTypeId)) return true;
        return (fromType == PinType.NUMBER && toType == PinType.BOOLEAN)
                || (fromType == PinType.BOOLEAN && toType == PinType.NUMBER);
    }

    public void removeLinksTo(int nodeId, String pinId) {
        if (links.removeIf(l -> l.getToNodeId() == nodeId && l.getToPinId().equals(pinId))) {
            invalidateTopologyCache();
        }
    }

    public void removeLinksFrom(int nodeId, String pinId) {
        if (links.removeIf(l -> l.getFromNodeId() == nodeId && l.getFromPinId().equals(pinId))) {
            invalidateTopologyCache();
        }
    }

    public void evaluate(SputnikBlockEntity blockEntity) {
        if (cachedTopologicalOrder == null || cachedOutgoing == null) {
            Map<Integer, List<SputnikLink>> outgoing = new HashMap<>();
            for (SputnikLink link : links) {
                outgoing.computeIfAbsent(link.getFromNodeId(), k -> new ArrayList<>()).add(link);
            }
            cachedOutgoing = outgoing;
            cachedTopologicalOrder = getTopologicalOrder();
        }

        evalPinValues.clear();
        List<SputnikNode> sorted = cachedTopologicalOrder;
        Map<Integer, List<SputnikLink>> outgoing = cachedOutgoing;

        for (SputnikNode node : sorted) {
            INodeHandler handler = SputnikNodeRegistry.get(node.getTypeId());
            if (handler == null) continue;

            evalNodeInputs.clear();
            for (SputnikPin pin : node.getInputs()) {
                String key = node.getId() + ":" + pin.getId();
                Object val = evalPinValues.get(key);
                if (val != null) {
                    evalNodeInputs.put(pin.getId(), val);
                }
            }

            evalNodeOutputs.clear();
            NodeExecutionContext ctx = new NodeExecutionContext(blockEntity, evalNodeInputs, evalNodeOutputs);
            handler.execute(node, ctx);

            node.getRuntimeValues().clear();
            node.getRuntimeValues().putAll(evalNodeInputs);
            node.getRuntimeValues().putAll(evalNodeOutputs);

            List<SputnikLink> outLinks = outgoing.get(node.getId());
            if (outLinks != null) {
                for (SputnikLink link : outLinks) {
                    Object outVal = evalNodeOutputs.get(link.getFromPinId());
                    if (outVal != null) {
                        evalPinValues.put(link.getToNodeId() + ":" + link.getToPinId(), outVal);
                    }
                }
            }
        }
    }

    private List<SputnikNode> getTopologicalOrder() {
        Map<Integer, Set<Integer>> inDegree = new HashMap<>();
        Map<Integer, List<Integer>> adj = new HashMap<>();

        for (SputnikNode node : nodes) {
            inDegree.put(node.getId(), new HashSet<>());
            adj.put(node.getId(), new ArrayList<>());
        }

        for (SputnikLink link : links) {
            if (inDegree.containsKey(link.getToNodeId()) && adj.containsKey(link.getFromNodeId())) {
                inDegree.get(link.getToNodeId()).add(link.getFromNodeId());
                adj.get(link.getFromNodeId()).add(link.getToNodeId());
            }
        }

        PriorityQueue<Integer> queue = new PriorityQueue<>();
        for (Map.Entry<Integer, Set<Integer>> entry : inDegree.entrySet()) {
            if (entry.getValue().isEmpty()) {
                queue.add(entry.getKey());
            }
        }

        List<SputnikNode> result = new ArrayList<>(nodes.size());
        Set<Integer> visited = new HashSet<>();

        while (!queue.isEmpty()) {
            int curr = queue.poll();
            if (!visited.add(curr)) continue;
            SputnikNode node = findNode(curr);
            if (node != null) {
                result.add(node);
            }

            for (int neighbor : adj.getOrDefault(curr, List.of())) {
                Set<Integer> preds = inDegree.get(neighbor);
                if (preds != null) {
                    preds.remove(curr);
                    if (preds.isEmpty()) {
                        queue.add(neighbor);
                    }
                }
            }
        }

        List<SputnikNode> cyclicRemainder = new ArrayList<>();
        for (SputnikNode node : nodes) {
            if (!visited.contains(node.getId())) {
                cyclicRemainder.add(node);
            }
        }
        cyclicRemainder.sort(Comparator.comparingInt(SputnikNode::getId));
        result.addAll(cyclicRemainder);

        return result;
    }

    public static SputnikGraph createDefault() {
        SputnikGraph g = new SputnikGraph();

        SputnikNode n1 = new SputnikNode(g.allocateNodeId(), "constant_number", 100, 140);
        n1.setCustomNumber(8.773);
        g.addNode(n1);

        SputnikNode n2 = new SputnikNode(g.allocateNodeId(), "math_add", 340, 120);
        g.addNode(n2);

        SputnikNode n3 = new SputnikNode(g.allocateNodeId(), "display", 560, 130);
        g.addNode(n3);

        g.addLink(n1.getId(), "val", n2.getId(), "a");
        g.addLink(n2.getId(), "out", n3.getId(), "in");

        return g;
    }
}
