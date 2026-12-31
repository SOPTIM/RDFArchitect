<!--
  -    Copyright (c) 2024-2026 SOPTIM AG
  -
  -    Licensed under the Apache License, Version 2.0 (the "License");
  -    you may not use this file except in compliance with the License.
  -    You may obtain a copy of the License at
  -
  -        http://www.apache.org/licenses/LICENSE-2.0
  -
  -    Unless required by applicable law or agreed to in writing, software
  -    distributed under the License is distributed on an "AS IS" BASIS,
  -    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  -    See the License for the specific language governing permissions and
  -    limitations under the License.
  -
  -->

<script>
    import "@xyflow/svelte/dist/style.css";
    import {
        Background,
        SvelteFlow,
        useEdges,
        useNodes,
        useNodesInitialized,
        useSvelteFlow,
    } from "@xyflow/svelte";
    import { onDestroy, onMount, setContext, tick, untrack } from "svelte";

    import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
    import { shortcutStore } from "$lib/eventhandling/shortcutStore.svelte.js";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import {
        propertyEditorRequest,
        superClassFocusRequest,
    } from "$lib/propertyEditorRequest.svelte.js";
    import SvelteFlowEdgeContextMenu from "$lib/rendering/svelteflow/components/contextmenu/SvelteFlowEdgeContextMenu.svelte";
    import InheritanceEdge from "$lib/rendering/svelteflow/components/edge/InheritanceEdge.svelte";
    import { EDGE_INTERACTION_CONFIG } from "$lib/rendering/svelteflow/interaction/edgeInteractionConfig.js";
    import {
        editorState,
        forceReloadTrigger,
        multiSelectState,
    } from "$lib/sharedState.svelte.js";
    import { versionControlStore } from "$lib/stores/versionControlStore.ts";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";
    import { userSettings } from "$lib/userSettings.svelte.js";

    import ClassNode from "./components/ClassNode.svelte";
    import SvelteFlowClassContextMenu from "./components/contextmenu/SvelteFlowClassContextMenu.svelte";
    import SvelteFlowPaneContextMenu from "./components/contextmenu/SvelteFlowPaneContextMenu.svelte";
    import DiagramLabelNode from "./components/DiagramLabelNode.svelte";
    import AssociationEdge from "./components/edge/AssociationEdge.svelte";
    import EdgeMarkers from "./components/edge/EdgeMarkers.svelte";
    import {
        moveDockingPointWithBorder,
        projectPointOntoRectBorder,
    } from "./components/edge/edgeUtils.ts";
    import SvelteFlowPropertyContextMenu from "./components/SvelteFlowPropertyContextMenu.svelte";
    import {
        decorateEdges,
        elevateEdges,
        isRaisedBySelection,
        getDiagramBounds,
        classesNeedingLayout,
        edgesNeedingLayout,
        edgesOfClasses,
        edgesToRerouteAfterMove,
        hiddenUntilLaidOut,
        laidOut,
        needsFullLayout,
        shown,
        onlySelectedEdgeId,
    } from "./diagram/diagramElements.js";
    import { LABEL_NODE_TYPE, labelsOf } from "./diagram/labelNodes.js";
    import { ContextMenuController } from "./interaction/contextMenus.svelte.js";
    import {
        DIAGRAM_SELECTION_CONTEXT,
        DiagramSelectionController,
    } from "./interaction/diagramSelection.svelte.js";
    import {
        associationEditTarget,
        isEditableEdge,
    } from "./interaction/edgeEditing.js";
    import { EdgeLayoutPersistence } from "./interaction/edgeLayoutPersistence.js";
    import {
        applyLayoutedEdges,
        moveEdgePointsWithDraggedClasses,
        updateDockingPoints,
    } from "./interaction/edgePointOperations.js";
    import { EdgePointController } from "./interaction/edgePoints.svelte.js";
    import { labelHighlight } from "./interaction/labelHighlight.svelte.js";
    import { LabelLayoutController } from "./interaction/labelLayout.js";
    import {
        clearHeldModifiers,
        heldModifiers,
        syncHeldModifiers,
    } from "./interaction/modifierKeys.svelte.js";
    import { NodeOrderController } from "./interaction/nodeOrder.svelte.js";
    import { PanController } from "./interaction/panController.svelte.js";
    import {
        propertyContextMenu,
        propertySelection,
    } from "./interaction/propertyInteraction.svelte.js";
    import { layoutDiagram, prewarmLayout } from "./layout/elkLayout.js";
    import { PARTIAL_LAYOUT_CONFIG } from "./layout/layoutConfig.js";
    import {
        edgesNotReroutedToast,
        FULL_LAYOUT_FAILED_TOAST,
        LAYOUT_NOT_SAVED_TOAST,
        layoutClassesToast,
        PARTIAL_LAYOUT_FAILED_TOAST,
        RESET_LAYOUT_TOAST,
        rerouteAllEdgesToast,
        rerouteEdgeToast,
    } from "./layout/layoutToasts.js";
    import {
        computePartialLayout,
        RoutingTimeoutError,
    } from "./layout/partialLayout.js";

    let {
        nodes: inputNodes,
        edges: inputEdges,
        svelteFlowAPI = $bindable({}),
        isLoading = $bindable(false),
    } = $props();

    const nodeTypes = {
        class: ClassNode,
        label: DiagramLabelNode,
    };
    const edgeTypes = {
        association: AssociationEdge,
        inheritance: InheritanceEdge,
    };

    const nodeOrderCtrl = new NodeOrderController({
        getNodes: () => nodes,
        setNodes: value => (nodes = value),
        getSelectedIds: () => selectedNodeIdSet(),
    });

    const contextMenus = new ContextMenuController({
        getSvelteFlow: () => svelteFlowAPI?.svelteFlow,
        getIsReadOnly: () => isWorkspaceReadOnly,
        getEdges: () => edges,
        selectEdge: edgeId => selectOnlyEdge(edgeId),
    });

    const edgePoints = new EdgePointController({
        getEdges: () => edges,
        setEdges: value => (edges = value),
        getSvelteFlow: () => svelteFlowAPI?.svelteFlow,
        isReadOnly: () => isWorkspaceReadOnly ?? false,
        selectEdge: edgeId => selectOnlyEdge(edgeId),
        contextMenus,
    });

    const pan = new PanController({
        getSvelteFlow: () => svelteFlowAPI?.svelteFlow,
        getContainer: () => containerEl,
    });

    const selection = new DiagramSelectionController({
        getNodes: () => nodes,
        setNodes: value => (nodes = value),
        getEdges: () => edges,
        setEdges: value => (edges = value),
        pan,
        contextMenus,
        nodeOrder: nodeOrderCtrl,
    });

    const labelLayout = new LabelLayoutController({
        getNodes: () => nodes,
        setNodes: value => (nodes = value),
        getEdges: () => edges,
        getTarget: () => diagramTarget(),
    });

    const edgeLayouts = new EdgeLayoutPersistence({
        getEdges: () => edges,
        setEdges: value => (edges = value),
        getTarget: () => diagramTarget(),
        isReadOnly: () => isWorkspaceReadOnly ?? false,
        getLabelsOf: savedEdges =>
            labelLayout.manuallyPlacedLabelsOfEdges(savedEdges),
    });

    // svelte-ignore state_referenced_locally
    let nodes = $state.raw(inputNodes.map(hiddenUntilLaidOut));
    // svelte-ignore state_referenced_locally
    let edges = $state.raw(inputEdges.map(hiddenUntilLaidOut));
    let isWorkspaceReadOnly = $state();
    let containerEl;

    let lastSelectedDiagramId = null;

    let selectionZKey = "";

    let nodesInitialized = useNodesInitialized();
    let layouted = $state(false);

    let selectionZFrame = null;
    let boxSelecting = $state(false);
    /**
     * The last seen position per dragged node id, to compute the delta for moving attached end
     * points live during a class drag.
     */
    let lastDragPositions = new Map();
    /** The moved classes whose edges are being rerouted, saved once the routes are there. */
    let movedClassesBeingRerouted = null;
    let destroyed = false;
    let classBounds = new Map();
    let classBoundsDiagramId = null;
    let dockingPointsCheckPending = false;

    let hasFittedView = false;
    let contextMenuEdge = $derived(
        contextMenus.edgeRequest
            ? edges.find(edge => edge.id === contextMenus.edgeRequest.edgeId)
            : null,
    );
    let classNodes = $derived(
        nodes.filter(node => node.type !== LABEL_NODE_TYPE),
    );
    let diagramNeedsFullLayout = $derived(needsFullLayout(nodes));
    let applyLayout = $derived(
        nodesInitialized.current && !layouted && diagramNeedsFullLayout,
    );
    let hasPendingLayout = $derived(
        !diagramNeedsFullLayout &&
            (classesNeedingLayout(nodes).length > 0 ||
                edgesNeedingLayout(edges).length > 0),
    );
    let applyPendingLayout = $derived(
        nodesInitialized.current && !layouted && hasPendingLayout,
    );

    $effect(() => {
        if (!inputNodes || !inputEdges) {
            return;
        }
        untrack(syncDiagramElements);
    });

    $effect(() => {
        forceReloadTrigger.subscribe();
        applyAutoLayoutIfNeeded();
    });

    $effect(() => {
        labelLayout.sync(nodes, edges);
    });

    $effect(() => {
        const currentEdges = edges;
        untrack(() => edgeLayouts.track(currentEdges));
    });

    $effect(() => {
        const currentNodes = nodes;
        untrack(() => {
            moveDockingPointsOfResizedClasses(currentNodes);
            const edgesWithoutDefaultLoops = edges;
            edgePoints.addDefaultSelfLoops(currentNodes);
            edgeLayouts.saveAutomatically(edgesWithoutDefaultLoops, edges);
            redockDetachedDockingPoints(currentNodes);
        });
    });

    $effect(() => {
        forceReloadTrigger.subscribe();
        editorState.selectedWorkspace.subscribe();
        editorState.selectedDiagram.subscribe();
        refreshReadOnlyState();
    });

    $effect(() => {
        editorState.focusedClassUUID.subscribe();
        focusRequestedClassInDiagram();
    });

    $effect(() => {
        editorState.selectedClass.subscribe();
        untrack(resetTempFrontWhenNoClassOpen);
    });

    $effect(() => {
        editorState.selectedDiagram.subscribe();
        untrack(clearSelectionOnDiagramChange);
    });

    $effect(() => {
        multiSelectState.subscribe();
        untrack(scheduleSelectionZIndices);
    });

    $effect(() => {
        multiSelectState.subscribe();
        editorState.selectedClass.subscribe();
        selection.hasClearableSelection();
        untrack(keepEscapeHandlerOnTop);
    });

    $effect(() => {
        const readOnly = isWorkspaceReadOnly ?? false;
        const currentEdges = edges;
        untrack(() => {
            let changed = false;
            const next = currentEdges.map(edge => {
                if ((edge.data?.readOnly ?? false) === readOnly) {
                    return edge;
                }
                changed = true;
                return { ...edge, data: { ...edge.data, readOnly } };
            });
            if (changed) {
                edges = next;
            }
        });
    });

    $effect(() => {
        const currentEdges = edges;
        const editedEdgeId = onlySelectedEdgeId(currentEdges);
        const next = elevateEdges(
            currentEdges,
            edge =>
                isRaisedBySelection(edge, editedEdgeId) ||
                labelHighlight.isHeld(labelsOf(edge.data)),
        );
        if (next !== currentEdges) {
            edges = next;
        }
    });

    onMount(() => {
        svelteFlowAPI = {
            svelteFlow: useSvelteFlow(),
            nodes: useNodes(),
            edges: useEdges(),
            useNodesInitialized: useNodesInitialized(),
        };
        prewarmLayout();

        const el = containerEl;
        el.addEventListener("pointerdown", onContainerPointerDown, true);
        el.addEventListener("pointermove", onContainerPointerMove, true);
        el.addEventListener("pointerleave", edgePoints.handlePointerLeave);
        el.addEventListener("click", onContainerClick, true);
        el.addEventListener("contextmenu", onContainerContextMenu, true);
        window.addEventListener("pagehide", saveEdgeLayoutsOnPageHide);
        window.addEventListener("keyup", edgePoints.stopDeleteBrush);
        window.addEventListener("blur", edgePoints.stopDeleteBrush);

        const unregisterAddBendPoint = shortcutStore.register(
            "diagram-add-bend-point-at-cursor",
            ["ctrl", "q"],
            event => !isLoading && edgePoints.addBendPointAtCursor(event),
        );
        const unregisterDeleteEdgePoint = shortcutStore.register(
            "diagram-delete-edge-point-at-cursor",
            ["ctrl", "shift", "q"],
            () => !isLoading && edgePoints.deleteEdgePointAtCursor(),
        );
        const unregisterLayoutAtCursor = shortcutStore.register(
            "diagram-layout-at-cursor",
            ["alt", "q"],
            layoutAtCursor,
        );
        const unregisterUnsavedChanges =
            versionControlStore.registerUnsavedChanges({
                isBusy: () =>
                    isLoading ||
                    edgeLayouts.isDragging ||
                    labelLayout.dragActive,
                save: () =>
                    Promise.all([edgeLayouts.saveNow(), labelLayout.settled()]),
            });

        return () => {
            el.removeEventListener("pointerdown", onContainerPointerDown, true);
            el.removeEventListener("pointermove", onContainerPointerMove, true);
            el.removeEventListener(
                "pointerleave",
                edgePoints.handlePointerLeave,
            );
            el.removeEventListener("click", onContainerClick, true);
            el.removeEventListener("contextmenu", onContainerContextMenu, true);
            window.removeEventListener("pagehide", saveEdgeLayoutsOnPageHide);
            window.removeEventListener("keyup", edgePoints.stopDeleteBrush);
            window.removeEventListener("blur", edgePoints.stopDeleteBrush);
            unregisterAddBendPoint();
            unregisterDeleteEdgePoint();
            unregisterLayoutAtCursor();
            unregisterUnsavedChanges();
        };
    });

    onDestroy(() => {
        destroyed = true;
        saveMoveBeingRerouted();
        edgeLayouts.dispose();
        eventStack.removeEvent(selection.escapeClearSelection);
        if (selectionZFrame !== null) {
            cancelAnimationFrame(selectionZFrame);
        }
    });

    function diagramTarget() {
        return {
            workspaceName: editorState.selectedWorkspace.getValue(),
            schemaName: editorState.selectedGraph.getValue(),
            diagramUUID: editorState.selectedDiagram.getProperty("id"),
        };
    }

    function saveEdgeLayoutsOnPageHide() {
        saveMoveBeingRerouted({ keepalive: true });
        edgeLayouts.saveAll({ keepalive: true });
    }

    function onContainerPointerDown(event) {
        selection.notifyPointerDown();
        pan.handleContainerPointerDown(event);
    }

    function onContainerPointerMove(event) {
        edgePoints.handlePointerMove(event);
    }

    function onContainerClick(event) {
        pan.handleContainerClickCapture(event);
    }

    function onContainerContextMenu(event) {
        pan.handleContainerContextMenuCapture(event);
        if (event.defaultPrevented) {
            return;
        }
        edgePoints.routeEdgePointContextMenu(event);
    }

    function applyAutoLayoutIfNeeded() {
        if (applyLayout) {
            applyELKLayout();
        } else if (applyPendingLayout) {
            layoutNewElements();
        } else if (!diagramNeedsFullLayout && !hasPendingLayout) {
            isLoading = false;
            fitInitiallyIfNeeded();
        }
    }

    function fitInitiallyIfNeeded() {
        if (hasFittedView || !nodesInitialized.current) {
            return;
        }
        untrack(() => fitViewIncludingEdgePoints({ duration: 0 }));
    }

    async function refreshReadOnlyState() {
        const workspace = editorState.selectedWorkspace.getValue();
        isWorkspaceReadOnly = workspace
            ? await workspaceStore.isReadOnly(workspace)
            : false;
    }

    function resetTempFrontWhenNoClassOpen() {
        if (!editorState.selectedClass.getProperty("id")) {
            nodeOrderCtrl.resetTemporaryFront();
        }
    }

    function clearSelectionOnDiagramChange() {
        const diagramId = editorState.selectedDiagram.getProperty("id");
        if (diagramId === lastSelectedDiagramId) {
            return;
        }
        lastSelectedDiagramId = diagramId;
        labelHighlight.clear();
        propertySelection.clear();
        contextMenus.close();
        pan.clearBoxMode();
        multiSelectState.clear();
    }

    function scheduleSelectionZIndices() {
        if (boxSelecting || selectionZFrame !== null) {
            return;
        }
        selectionZFrame = requestAnimationFrame(() => {
            selectionZFrame = null;
            applySelectionZIndices();
        });
    }

    function applySelectionZIndices() {
        const selectedNodeIds = selectedNodeIdSet();
        const key = selectionContentKey(selectedNodeIds);
        if (key === selectionZKey) {
            return;
        }
        selectionZKey = key;
        nodes = nodeOrderCtrl.applyZIndices(nodes);
    }

    function keepEscapeHandlerOnTop() {
        eventStack.removeEvent(selection.escapeClearSelection);
        if (!selection.hasClearableSelection()) {
            return;
        }
        eventStack.addEvent(selection.escapeClearSelection);
        tick().then(() => {
            if (!selection.hasClearableSelection()) {
                return;
            }
            eventStack.removeEvent(selection.escapeClearSelection);
            eventStack.addEvent(selection.escapeClearSelection);
        });
    }

    function openClassFromMenu(classUuid) {
        const node = classNodes.find(candidate => candidate.id === classUuid);
        if (node) {
            selection.openClass(node);
        }
    }

    /**
     * Takes over the nodes and edges of a newly loaded diagram. The edges of the diagram shown
     * before are saved first, while their classes and labels are still shown, so the labels moved
     * along with them are saved at the right place.
     */
    function syncDiagramElements() {
        saveMoveBeingRerouted();
        const nextEdges = decorateEdges(inputEdges).map(hiddenUntilLaidOut);
        edgeLayouts.load(nextEdges);
        const diagramId = editorState.selectedDiagram.getProperty("id");
        if (diagramId !== classBoundsDiagramId) {
            classBoundsDiagramId = diagramId;
            classBounds = new Map();
        }
        labelLayout.reset();
        const nextNodes = inputNodes.map(hiddenUntilLaidOut);
        const nextNeedsLayout =
            classesNeedingLayout(nextNodes).length > 0 ||
            edgesNeedingLayout(nextEdges).length > 0;

        nodeOrderCtrl.sync(nextNodes);
        nodes = nodeOrderCtrl.applyZIndices(nextNodes);
        selectionZKey = selectionContentKey(selectedNodeIdSet());
        edges = nextEdges;
        dockingPointsCheckPending = true;
        resetDiagramSyncState(nextNeedsLayout);
    }

    function selectedNodeIdSet() {
        return new Set(
            multiSelectState.getSelected().map(entry => entry.classUuid),
        );
    }

    function selectionContentKey(idSet) {
        return [...idSet].sort().join("|");
    }

    function resetDiagramSyncState(needsLayoutAfterSync) {
        layouted = false;
        isLoading = needsLayoutAfterSync;
    }

    function focusRequestedClassInDiagram() {
        const focusClassUUID = editorState.focusedClassUUID.getValue();
        if (!focusClassUUID || !nodesInitialized.current) {
            return;
        }

        if (!svelteFlowAPI?.svelteFlow) {
            return;
        }

        const focusNode = nodes.find(node => node.id === focusClassUUID);
        if (!focusNode) {
            return;
        }

        queueMicrotask(() => {
            nodeOrderCtrl.bringToFrontTemporarily(focusNode.id);
            svelteFlowAPI.svelteFlow.fitView({
                nodes: [focusNode],
                padding: "14%",
                duration: 400,
                maxZoom: 1.6,
            });
            editorState.focusedClassUUID.updateValue(null);
        });
    }

    /**
     * Keeps the docking points on the border of classes whose size changed, e.g. a class that shrank
     * after its attributes were deleted. The bounds of each class are remembered per diagram, also
     * across a reload of the diagram, so a class that is rendered smaller than before is noticed.
     * The moved docking points are not saved on their own, see
     * {@link EdgeLayoutPersistence#acceptWithoutSaving}.
     */
    function moveDockingPointsOfResizedClasses(currentNodes) {
        const resizedClasses = new Map();
        for (const node of currentNodes) {
            if (node.type === LABEL_NODE_TYPE || !node.measured?.width) {
                continue;
            }
            const bounds = {
                x: node.position.x,
                y: node.position.y,
                width: node.measured.width,
                height: node.measured.height,
            };
            const previous = classBounds.get(node.id);
            if (
                previous &&
                (previous.width !== bounds.width ||
                    previous.height !== bounds.height)
            ) {
                resizedClasses.set(node.id, { previous, bounds });
            }
            classBounds.set(node.id, bounds);
        }
        if (resizedClasses.size === 0) {
            return;
        }
        const previousEdges = edges;
        edges = updateDockingPoints(edges, (point, classId) => {
            const resized = resizedClasses.get(classId);
            if (!resized) {
                return point;
            }
            return {
                ...point,
                ...moveDockingPointWithBorder(
                    point,
                    resized.previous,
                    resized.bounds,
                ),
            };
        });
        edgeLayouts.acceptWithoutSaving(previousEdges, edges);
    }

    /**
     * Puts stored docking points that are off the border of their class back onto it, once per
     * loaded diagram as soon as its classes are measured. A docking point comes off the border when
     * its class changed while the edge was not shown, e.g. the class grew while a filter hid the
     * edge, or when the layout data was changed outside of this diagram. The redocked docking
     * points are not saved on their own, see {@link EdgeLayoutPersistence#acceptWithoutSaving}.
     */
    function redockDetachedDockingPoints(currentNodes) {
        if (!dockingPointsCheckPending) {
            return;
        }
        const classRects = new Map();
        for (const node of currentNodes) {
            if (node.type === LABEL_NODE_TYPE) {
                continue;
            }
            if (!node.measured?.width) {
                return;
            }
            classRects.set(node.id, {
                x: node.position.x,
                y: node.position.y,
                width: node.measured.width,
                height: node.measured.height,
            });
        }
        dockingPointsCheckPending = false;
        const previousEdges = edges;
        edges = updateDockingPoints(edges, (point, classId) => {
            const rect = classRects.get(classId);
            if (!rect) {
                return point;
            }
            const docked = projectPointOntoRectBorder(rect, point);
            const distance = Math.hypot(docked.x - point.x, docked.y - point.y);
            if (
                distance <=
                EDGE_INTERACTION_CONFIG.dockingPointBorderTolerancePx
            ) {
                return point;
            }
            return { ...point, ...docked };
        });
        edgeLayouts.acceptWithoutSaving(previousEdges, edges);
    }

    function handleNodeDragStart({ nodes: draggedNodes }) {
        if (userSettings.get("rerouteEdgesOfMovedClasses", false)) {
            edgeLayouts.saveAll();
        }
        edgeLayouts.beginNodeDrag();
        lastDragPositions.clear();
        for (const node of draggedNodes) {
            lastDragPositions.set(node.id, {
                x: node.position.x,
                y: node.position.y,
            });
        }
    }

    function handleNodeDrag({ nodes: draggedNodes }) {
        edges = moveEdgePointsWithDraggedClasses(
            edges,
            draggedNodes,
            lastDragPositions,
        );
        for (const node of draggedNodes) {
            lastDragPositions.set(node.id, {
                x: node.position.x,
                y: node.position.y,
            });
        }
    }

    function handleNodeMove(nodeMoveEvent, isLabelDrag) {
        const movedNodes = nodeMoveEvent.nodes ?? [];
        if (isLabelDrag) {
            const movedLabels = movedNodes.filter(
                node => node.type === LABEL_NODE_TYPE,
            );
            if (movedLabels.length > 0) {
                labelLayout.handleMove(movedLabels);
            }
            return;
        }
        const movedClasses = movedNodes.filter(
            node => node.type !== LABEL_NODE_TYPE,
        );
        if (
            movedClasses.length > 0 &&
            !isWorkspaceReadOnly &&
            userSettings.get("rerouteEdgesOfMovedClasses", false)
        ) {
            rerouteEdgesOfMovedClasses(movedClasses);
            return;
        }
        saveMovedClasses(movedClasses);
    }

    function saveMovedClasses(movedClasses, { keepalive = false } = {}) {
        edgeLayouts.saveDiagramLayout({
            classes: toClassPositionDTOs(movedClasses),
            labels: labelLayout.manuallyPlacedLabelsOf(movedClasses),
            keepalive,
        });
    }

    /**
     * Routes the edges of moved classes anew and saves them together with the move, as one step in
     * the history. Edges between moved classes and loops moved along with their classes and keep
     * their course. Routing that takes longer than `moveTimeoutMs` is given up: the move is saved
     * on its own and a toast tells the edges were not rerouted.
     */
    function rerouteEdgesOfMovedClasses(movedClasses) {
        const edgeIds = edgesToRerouteAfterMove(
            edges,
            movedClasses.map(node => node.id),
        );
        if (edgeIds.size === 0) {
            saveMovedClasses(movedClasses);
            return;
        }
        runPartialLayout({
            edgeIds,
            movedClasses,
            routingTimeoutMs: PARTIAL_LAYOUT_CONFIG.routing.moveTimeoutMs,
        });
    }

    /**
     * Saves a move whose edges are still being rerouted without the routes, e.g. before another
     * diagram is shown or the page is left, so the move is not lost.
     */
    function saveMoveBeingRerouted({ keepalive = false } = {}) {
        if (movedClassesBeingRerouted) {
            saveMovedClasses(movedClassesBeingRerouted, { keepalive });
            movedClassesBeingRerouted = null;
        }
    }

    function toClassPositionDTOs(classNodesToSave) {
        return classNodesToSave.map(node => ({
            classUUID: node.id,
            xPosition: node.position.x,
            yPosition: node.position.y,
            zPosition: nodeOrderCtrl.rankOf(node.id),
        }));
    }
    function selectOnlyEdge(edgeId) {
        edges = edges.map(edge => ({
            ...edge,
            selected: edge.id === edgeId,
        }));
    }
    /**
     * Selects only the clicked edge on a plain left click. Independent of the class-based auto
     * selection: clicking an edge always selects just that edge.
     */
    function handleEdgeClick({ edge, event }) {
        if (!edge?.id) return;
        selectOnlyEdge(edge.id);
        if (event?.detail === 2) {
            openEdgeEditor(edge);
        }
    }

    /**
     * Opens what an edge stands for: the association editor with the association end focused, or
     * the class editor of the sub class with its super class focused.
     */
    function openEdgeEditor(edge) {
        if (edge?.type === "inheritance") {
            superClassFocusRequest.open(edge.source);
            openClassFromMenu(edge.source);
            return;
        }
        const target = associationEditTarget(edge);
        if (target) {
            propertyEditorRequest.open(target);
        }
    }

    function handleEditEdge({ edgeId }) {
        openEdgeEditor(edges.find(edge => edge.id === edgeId));
    }

    /**
     * Lays out the classes and saves the result. A layout that finishes after another diagram was
     * loaded is dropped, otherwise it would be saved into that diagram.
     *
     * @param {object} [options]
     * @param {boolean} [options.reset] whether the user asked for it with **Reset Layout**, which
     *     names the step in the history and shows a toast. Otherwise the layout is automatic and no
     *     step of its own. Edge points not saved yet are saved first, so an undo brings them back.
     */
    export async function applyELKLayout({ reset = false } = {}) {
        if (!isLoading) isLoading = true;
        layouted = true;
        if (reset) {
            edgeLayouts.saveAll();
        }
        const laidOutInput = inputNodes;
        try {
            const [{ nodes: layoutedNodes, layoutedEdges }] = await Promise.all(
                [layoutDiagram(classNodes, edges), refreshReadOnlyState()],
            );
            if (isOutdated(laidOutInput)) {
                return;
            }
            nodes = layoutedNodes.map(laidOut);
            edges = applyLayoutedEdges(
                edges,
                layoutedEdges,
                EDGE_INTERACTION_CONFIG.collinearBendPointTolerancePx,
            ).map(laidOut);
            const saved = edgeLayouts.saveDiagramLayout({
                classes: toClassPositionDTOs(classNodes),
                labels: labelLayout.resetPositions(),
                allEdges: true,
                automatic: !reset,
                action: reset ? "RESET_LAYOUT" : null,
            });
            labelLayout.sync(nodes, edges);
            await tick();
            await fitViewIncludingEdgePoints();
            if (reset) {
                showLayoutResult(saved, RESET_LAYOUT_TOAST);
            }
        } catch (error) {
            // The diagram keeps the positions it has; leaving the spinner up would only look
            // like a layout that never finishes.
            console.error("Laying out the diagram failed:", error);
            if (isOutdated(laidOutInput)) {
                return;
            }
            toastStore.error(
                FULL_LAYOUT_FAILED_TOAST.title,
                FULL_LAYOUT_FAILED_TOAST.description,
            );
        } finally {
            if (inputNodes === laidOutInput) {
                nodes = nodes.map(shown);
                edges = edges.map(shown);
                isLoading = false;
            }
        }
    }

    /** Whether another diagram was loaded or this one was closed since a layout was started. */
    function isOutdated(laidOutInput) {
        return destroyed || inputNodes !== laidOutInput;
    }

    /**
     * Places the given classes into the current layout and routes their edges and the given edges,
     * while every other class keeps its position, see {@link computePartialLayout}. The diagram is
     * blocked with the loading overlay meanwhile, like during {@link applyELKLayout}; a call while a
     * layout is running is ignored. The result is saved in one request, so it is one step in the
     * history. Edge points not saved yet are saved first, so an undo brings them back. A result that
     * finishes after another diagram was loaded is dropped.
     *
     * @param {object} options what to lay out
     * @param {Iterable<string>} [options.classIds] the ids of the classes to place; they have to be
     *     measured
     * @param {Iterable<string>} [options.edgeIds] the ids of further edges to route
     * @param {string} [options.action] the layout action the user started, which names the step
     *     in the history
     * @param {Array<string>} [options.actionClasses] the classes the action was started on
     * @returns {Promise<{positions: Map, routes: Map, saved: Promise<boolean>} | null>} the result
     *     and whether it could be saved, or null if nothing was laid out
     */
    export async function applyPartialLayout({
        classIds = [],
        edgeIds = [],
        action = null,
        actionClasses = null,
    }) {
        if (isLoading) {
            return null;
        }
        edgeLayouts.saveAll();
        return runPartialLayout({ classIds, edgeIds, action, actionClasses });
    }

    /** Shows the toast of a layout action once its result is saved, or that saving it failed. */
    async function showLayoutResult(saved, successToast) {
        if (await saved) {
            toastStore.success(successToast.title, successToast.description);
        } else {
            toastStore.error(
                LAYOUT_NOT_SAVED_TOAST.title,
                LAYOUT_NOT_SAVED_TOAST.description,
            );
        }
    }

    function classLabel(classId) {
        return classNodes.find(node => node.id === classId)?.data?.label ?? "";
    }

    /** Routes an edge anew, or gives a self-association its default shape again. */
    async function rerouteEdge(edgeId) {
        const edge = edges.find(candidate => candidate.id === edgeId);
        if (!edge) {
            return;
        }
        const result = await applyPartialLayout({
            edgeIds: [edgeId],
            action: "REROUTE_EDGE",
            actionClasses: [edge.source, edge.target],
        });
        if (result) {
            showLayoutResult(result.saved, rerouteEdgeToast(edge, classLabel));
        }
    }

    /**
     * Places the classes and routes the edges that need a layout, e.g. classes just added to the
     * diagram or a new association, when the diagram is loaded. The result is saved as automatic, so
     * it becomes part of the latest step in the history, usually the one that brought the classes or
     * edges into the diagram. While a redo is possible, e.g. right after an undo, it is only shown:
     * saving it would take the redo away.
     */
    async function layoutNewElements() {
        layouted = true;
        const applied = await runPartialLayout({
            classIds: untrack(() => classesNeedingLayout(nodes)),
            edgeIds: untrack(() => edgesNeedingLayout(edges)),
            automatic: true,
        });
        if (applied) {
            await tick();
            fitInitiallyIfNeeded();
        }
    }

    /**
     * Routes all edges of the given classes anew, as a step of its own in the history.
     *
     * @param {Array<string>} classIds the ids of the classes
     */
    async function rerouteAllEdgesOf(classIds) {
        const edgeIds = edgesOfClasses(edges, classIds);
        if (edgeIds.length === 0) {
            return;
        }
        const result = await applyPartialLayout({
            edgeIds,
            action: "REROUTE_ALL_EDGES",
            actionClasses: classIds,
        });
        if (result) {
            showLayoutResult(
                result.saved,
                rerouteAllEdgesToast(classIds.map(classLabel), edgeIds.length),
            );
        }
    }

    /**
     * Places the given classes anew next to the classes they are connected with and routes their
     * edges, as a step of its own in the history.
     *
     * @param {Array<string>} classIds the ids of the classes
     */
    async function layoutClasses(classIds) {
        const result = await applyPartialLayout({
            classIds,
            action: "LAYOUT_CLASSES",
            actionClasses: classIds,
        });
        if (result) {
            showLayoutResult(
                result.saved,
                layoutClassesToast(
                    classIds.map(classLabel),
                    result.routes.size,
                ),
            );
        }
    }

    /**
     * Alt+Q: lays out what is under the cursor. A class is placed anew together with the other
     * selected classes, if it is one of them; an edge is routed anew. Holding the keys does
     * nothing more.
     */
    function layoutAtCursor(event) {
        if (event?.repeat || isWorkspaceReadOnly) {
            return;
        }
        const classId = classIdAtCursor();
        if (classId) {
            const selected = multiSelectState
                .getSelected()
                .map(entry => entry.classUuid);
            layoutClasses(selected.includes(classId) ? selected : [classId]);
            return;
        }
        const edgeId = edgePoints.edgeIdAtCursor();
        if (edgeId) {
            rerouteEdge(edgeId);
        }
    }

    /** The id of the topmost class under the cursor, or null. */
    function classIdAtCursor() {
        const position = edgePoints.cursorFlowPosition();
        if (!position) {
            return null;
        }
        const hits = classNodes.filter(node => {
            const internal = svelteFlowAPI.svelteFlow?.getInternalNode(node.id);
            const origin = internal?.internals.positionAbsolute;
            const width = internal?.measured?.width;
            const height = internal?.measured?.height;
            return (
                origin &&
                width &&
                height &&
                position.x >= origin.x &&
                position.x <= origin.x + width &&
                position.y >= origin.y &&
                position.y <= origin.y + height
            );
        });
        return hits.length > 0
            ? hits.reduce((top, node) =>
                  (node.zIndex ?? 0) > (top.zIndex ?? 0) ? node : top,
              ).id
            : null;
    }

    /**
     * Runs a partial layout, see {@link applyPartialLayout}. Given `movedClasses`, the classes the
     * user just moved, they are saved together with the result, and also when the layout fails or
     * takes longer than `routingTimeoutMs`.
     */
    async function runPartialLayout({
        classIds = [],
        edgeIds = [],
        automatic = false,
        action = null,
        actionClasses = null,
        movedClasses = [],
        routingTimeoutMs = undefined,
    }) {
        isLoading = true;
        movedClassesBeingRerouted =
            movedClasses.length > 0 ? movedClasses : null;
        const laidOutInput = inputNodes;
        try {
            const [{ positions, routes, routingFailed }, redoPossible] =
                await Promise.all([
                    computePartialLayout({
                        classNodes,
                        edges,
                        classIds: new Set(classIds),
                        edgeIds: new Set(edgeIds),
                        routingTimeoutMs,
                    }),
                    automatic
                        ? versionControlStore.canRedo(undefined, true)
                        : false,
                    refreshReadOnlyState(),
                ]);
            const moveAlreadySaved =
                movedClasses.length > 0 && !movedClassesBeingRerouted;
            if (isOutdated(laidOutInput) || moveAlreadySaved) {
                return null;
            }
            movedClassesBeingRerouted = null;
            const previousEdges = edges;
            if (!redoPossible) {
                edgeLayouts.beginNodeDrag();
            }
            nodes = nodes.map(node =>
                positions.has(node.id)
                    ? { ...laidOut(node), position: positions.get(node.id) }
                    : node,
            );
            edges = applyLayoutedEdges(
                edges,
                routes,
                EDGE_INTERACTION_CONFIG.collinearBendPointTolerancePx,
            ).map(edge => (routes.has(edge.id) ? laidOut(edge) : edge));
            let saved = null;
            if (redoPossible) {
                edgeLayouts.acceptWithoutSaving(previousEdges, edges);
            } else {
                saved = savePartialLayout({
                    movedClasses,
                    positions,
                    routes,
                    automatic,
                    action,
                    actionClasses,
                });
            }
            labelLayout.sync(nodes, edges);
            if (routingFailed) {
                toastStore.warning(
                    "Edges not routed",
                    "Routing the edges took too long, so the new classes are placed and their edges drawn straight. Reset Layout lays out the whole diagram anew.",
                );
            }
            return { positions, routes, saved };
        } catch (error) {
            if (isOutdated(laidOutInput)) {
                console.error(
                    "Placing classes or routing edges failed:",
                    error,
                );
                return null;
            }
            saveMoveBeingRerouted();
            if (
                movedClasses.length > 0 &&
                error instanceof RoutingTimeoutError
            ) {
                const toast = edgesNotReroutedToast(
                    movedClasses.map(node => classLabel(node.id)),
                );
                toastStore.warning(toast.title, toast.description);
                return null;
            }
            console.error("Placing classes or routing edges failed:", error);
            toastStore.error(
                PARTIAL_LAYOUT_FAILED_TOAST.title,
                PARTIAL_LAYOUT_FAILED_TOAST.description,
            );
            return null;
        } finally {
            if (inputNodes === laidOutInput) {
                nodes = nodes.map(shown);
                edges = edges.map(shown);
                isLoading = false;
            }
        }
    }

    function savePartialLayout({
        movedClasses,
        positions,
        routes,
        automatic,
        action,
        actionClasses,
    }) {
        const classesToSave = [
            ...movedClasses,
            ...classNodes.filter(node => positions.has(node.id)),
        ];
        const resetLabels = labelLayout.resetPositionsOfEdges(
            new Set(routes.keys()),
        );
        return edgeLayouts.saveDiagramLayout({
            classes: toClassPositionDTOs(classesToSave),
            labels: [
                ...resetLabels,
                ...labelLayout.manuallyPlacedLabelsOf(classesToSave),
            ],
            automatic,
            edgeIds: movedClasses.length > 0 ? null : new Set(routes.keys()),
            action,
            actionClasses,
        });
    }

    /**
     * Fits the view to the diagram including the edge points of its edges, which may lie outside of
     * the classes.
     */
    export async function fitViewIncludingEdgePoints({ duration = 400 } = {}) {
        hasFittedView = true;
        const bounds = getDiagramBounds(nodes, edges, id =>
            svelteFlowAPI.svelteFlow.getInternalNode(id),
        );

        if (!bounds) {
            await svelteFlowAPI.svelteFlow.fitView({ duration });
            return;
        }

        return svelteFlowAPI.svelteFlow.fitBounds(bounds, {
            padding: "4.5%",
            duration,
        });
    }

    setContext(DIAGRAM_SELECTION_CONTEXT, selection);
</script>

<svelte:window
    onkeydown={syncHeldModifiers}
    onkeyup={syncHeldModifiers}
    onblur={clearHeldModifiers}
/>

<div
    bind:this={containerEl}
    class="diagram-canvas relative h-full w-full"
    class:ctrl-panning={pan.panningActive}
    class:box-selecting={boxSelecting}
>
    <SvelteFlow
        forceColorMode="light"
        bind:nodes
        bind:edges
        {nodeTypes}
        {edgeTypes}
        nodesDraggable={!isWorkspaceReadOnly &&
            !heldModifiers.shiftKey &&
            !heldModifiers.ctrlKey &&
            !heldModifiers.metaKey}
        elementsSelectable={true}
        nodesFocusable={false}
        zIndexMode={"manual"}
        onnodeclick={e => {
            if (e.node?.type === LABEL_NODE_TYPE) {
                return;
            }
            selection.handleNodeClick(e);
        }}
        onnodecontextmenu={e => {
            if (e.node?.type !== LABEL_NODE_TYPE) {
                contextMenus.handleNodeContextMenu(e);
            }
        }}
        onpaneclick={() => {
            contextMenus.close();
            propertySelection.clear();
        }}
        onpanecontextmenu={e => contextMenus.handlePaneContextMenu(e)}
        onedgecontextmenu={e => contextMenus.handleEdgeContextMenu(e)}
        onselectionchange={e =>
            selection.handleSelectionChange(e, boxSelecting)}
        onselectionstart={() => {
            boxSelecting = true;
        }}
        onedgeclick={e => handleEdgeClick(e)}
        onselectionend={() => {
            boxSelecting = false;
            selection.handleSelectionEnd();
            applySelectionZIndices();
        }}
        onnodedragstart={e => {
            // Dragging a label makes SvelteFlow clear the selection, because label nodes are not
            // selectable. Announcing the drag keeps the class selection from following along.
            selection.notifyNodeDragStart();
            if (e.targetNode?.type === LABEL_NODE_TYPE) {
                labelLayout.dragActive = true;
                return;
            }
            nodeOrderCtrl.bringToFrontTemporarily(e.node?.id);
            handleNodeDragStart(e);
        }}
        onnodedrag={e => {
            if (labelLayout.dragActive) {
                labelLayout.clampDragged(e.nodes ?? []);
            } else {
                handleNodeDrag(e);
            }
        }}
        onnodedragstop={e => {
            const wasLabelDrag = labelLayout.dragActive;
            labelLayout.dragActive = false;
            selection.notifyNodeDragStop();
            handleNodeMove(e, wasLabelDrag);
            if (wasLabelDrag) {
                labelLayout.sync(nodes, edges);
            }
        }}
        selectionMode={"partial"}
        selectionOnDrag={true}
        panOnDrag={false}
        selectionKey={"Shift"}
        connectionMode={"loose"}
        multiSelectionKey={"Shift"}
        deleteKey={null}
        zoomOnDoubleClick={false}
        minZoom={0.1}
        maxZoom={5}
    >
        <EdgeMarkers />
        <Background patternColor="#aaa" gap={16} />
    </SvelteFlow>

    <SvelteFlowPaneContextMenu
        request={contextMenus.paneRequest}
        disabled={isWorkspaceReadOnly}
        lockedWorkspaceName={editorState.selectedWorkspace.getValue()}
        lockedSchemaName={editorState.selectedGraph.getValue()}
        lockedPackage={editorState.selectedDiagram.getProperty("id")}
        classes={classNodes.map(node => ({
            id: node.id,
            schemaName: node.data?.schemaName,
        }))}
        onClose={() => contextMenus.close()}
    />
    <SvelteFlowClassContextMenu
        request={contextMenus.classRequest}
        disabled={!contextMenus.contextMenuClass}
        readOnly={isWorkspaceReadOnly}
        contextMenuClass={contextMenus.contextMenuClass}
        workspaceName={editorState.selectedWorkspace.getValue()}
        schemaName={editorState.selectedGraph.getValue()}
        nodeOrder={nodeOrderCtrl.nodeOrder}
        nodeCount={classNodes.length}
        onClose={() => contextMenus.close()}
        onOpenClass={openClassFromMenu}
        onSetLayer={e => nodeOrderCtrl.setLayer(e)}
        onPersistLayer={e => nodeOrderCtrl.persistLayer(e)}
        onRerouteEdges={rerouteAllEdgesOf}
        hasEdges={classIds => edgesOfClasses(edges, classIds).length > 0}
        onLayoutClasses={layoutClasses}
    />
    <SvelteFlowPropertyContextMenu
        request={propertyContextMenu.request}
        readOnly={isWorkspaceReadOnly}
        onClose={() => propertyContextMenu.close()}
    />
    <SvelteFlowEdgeContextMenu
        request={contextMenus.edgeRequest}
        disabled={!contextMenus.edgeRequest}
        readOnly={isWorkspaceReadOnly}
        edgeKind={contextMenuEdge?.type ?? null}
        canEdit={isEditableEdge(contextMenuEdge)}
        onClose={() => contextMenus.close()}
        onEditEdge={handleEditEdge}
        onAddBendPoint={edgePoints.handleEdgeAddBendPoint}
        onDeleteEdgePoint={edgePoints.handleEdgeDeleteEdgePoint}
        onRemoveBendPoints={edgePoints.handleEdgeRemoveBendPoints}
        onRemoveDockingPoints={edgePoints.handleEdgeRemoveDockingPoints}
        onRemoveAllEdgePoints={edgePoints.handleEdgeRemoveAllEdgePoints}
        onRerouteEdge={({ edgeId }) => rerouteEdge(edgeId)}
    />
</div>

<style>
    :global(.svelte-flow__node.pending-layout),
    :global(.svelte-flow__edge.pending-layout) {
        /* SvelteFlow sets visibility inline once a node is measured. */
        visibility: hidden !important;
    }

    /* Hide SvelteFlow's persistent multi-selection bounding box*/
    :global(.svelte-flow__selection-wrapper) {
        display: none;
    }

    .diagram-canvas :global(.svelte-flow__pane.selection) {
        cursor: default;
    }

    .diagram-canvas.ctrl-panning :global(.svelte-flow__pane),
    .diagram-canvas.ctrl-panning :global(.svelte-flow__node),
    .diagram-canvas.ctrl-panning :global(.svelte-flow__node *) {
        cursor: grabbing;
    }

    .diagram-canvas.box-selecting :global(.svelte-flow__pane),
    .diagram-canvas.box-selecting :global(.svelte-flow__node),
    .diagram-canvas.box-selecting :global(.svelte-flow__node *) {
        cursor: crosshair;
    }

    :global(.svelte-flow__selection) {
        border: 2px solid var(--color-border-select);
        background: var(--color-background-select);
    }
</style>
