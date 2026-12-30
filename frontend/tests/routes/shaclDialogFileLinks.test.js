/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 *
 */

import { flushSync, mount, unmount } from "svelte";
import { afterEach, beforeEach, expect, test, vi } from "vitest";

import { ClassType, editorState } from "../../src/lib/sharedState.svelte.js";
import ClassEditor from "../../src/routes/mainpage/classEditor/classEditor.svelte";
import SHACLClassSpecificPopUp from "../../src/routes/shacl/shaclclassspecific/SHACLClassSpecificPopUp.svelte";
import SHACLPropertySpecificDialog from "../../src/routes/shacl/SHACLPropertySpecificDialog.svelte";
import { reactiveProps } from "../monaco/reactiveProps.svelte.js";

const api = vi.hoisted(() => ({
    getShaclRelatedToClass: vi.fn(),
    getAssociationShacl: vi.fn(),
    getAttributeShacl: vi.fn(),
    getGeneratedShaclNamespacesAsString: vi.fn(),
    getClassesReferencingThisClass: vi.fn(),
}));
const goto = vi.hoisted(() => vi.fn());
const activate = vi.hoisted(() => vi.fn());

const SHAPE = { id: "http://ex/A.r-cardinality", line: 12, triples: "x" };
const ANONYMOUS = { id: "_:b0", line: null, triples: "y" };
const FILE = { fileId: "f1", fileName: "EQ.ttl", namespaces: "" };
const NAMED = { uuid: { value: "u1" }, label: { value: "A" } };
const CLASS_PROPS = { workspaceName: "ws", schemaName: "eq" };
const PROPERTY_PROPS = { ...CLASS_PROPS, classUuid: "c1", property: NAMED };
const CLASS_DTO = {
    uuid: "c1",
    prefix: "http://ex/",
    label: "A",
    stereotypes: [],
    attributes: [
        {
            uuid: "a1",
            prefix: "http://ex/",
            label: "size",
            multiplicity: "M:1..1",
            dataType: { prefix: "http://ex/", label: "String" },
            stereotypes: [],
        },
    ],
    associationPairs: [
        {
            from: {
                uuid: "r1",
                prefix: "http://ex/",
                label: "B",
                domain: "http://ex/A",
                multiplicity: "M:1..1",
            },
            to: {
                uuid: "r2",
                prefix: "http://ex/",
                label: "A",
                domain: "http://ex/B",
                multiplicity: "M:1..1",
            },
        },
    ],
    enumEntries: [],
};

/** What each dialog's request answers with when one file mentions the class or property. */
const MENTIONED_BY = {
    getShaclRelatedToClass: fileName => ({
        files: [
            {
                ...FILE,
                fileName,
                nodeShapes: [],
                propertyShapes: [],
                derivedPropertyShapes: [],
            },
        ],
        generated: { nodeShapes: [], propertyShapes: [] },
    }),
    getAssociationShacl: fileName => ({
        files: [{ ...FILE, fileName, propertyShapes: [SHAPE] }],
        generated: [],
    }),
};

let mounted;
let target;

function mountDialog(component, props) {
    target = document.createElement("div");
    document.body.append(target);
    const shown = reactiveProps({ ...props, showDialog: true });
    mounted = mount(component, { target, props: shown });
    return shown;
}

/** Selects a class of the merged view, which has no schema and an id of its own. */
function selectMergedClass() {
    editorState.selectedClassWorkspace.updateValue("ws");
    editorState.selectedClassGraph.updateValue(null);
    editorState.selectedClass.updateValue({
        type: ClassType.MERGED_CLASS,
        id: "merged",
    });
}

/** Answers like a backend that only knows class "c1" of schema "eq". */
function answerForClass(data) {
    return async ({ path }) =>
        path.workspaceName === "ws" &&
        path.schemaName === "eq" &&
        path.classUUID === "c1"
            ? { data }
            : { error: { status: 404 } };
}

vi.mock("$lib/api/generated/index.ts", () => api);
vi.mock("$app/navigation", () => ({ beforeNavigate: vi.fn(), goto }));
vi.mock("$app/environment", () => ({ browser: false }));
vi.mock("$lib/workspaceState.svelte.js", () => ({
    workspaceState: { activate },
}));
vi.mock("$lib/stores/classStore.ts", () => ({
    classStore: { getClassInfo: async () => CLASS_DTO },
}));
vi.mock("$lib/stores/datatypesStore.ts", () => ({
    datatypesStore: { getStereotypes: async () => [] },
}));
vi.mock("$lib/stores/workspaceStore.ts", () => ({
    workspaceStore: {
        isReadOnly: async () => false,
        getSelectableNamespaces: async () => [],
    },
}));
vi.mock(
    "../../src/routes/mainpage/classEditor/fetch-class-editor-context.js",
    () => ({
        getClasses: async () => [],
        getPackages: async () => [],
        getDataTypes: async () => [],
    }),
);

beforeEach(() => {
    vi.stubGlobal(
        "ResizeObserver",
        class {
            observe() {}
            disconnect() {}
        },
    );
    api.getGeneratedShaclNamespacesAsString.mockResolvedValue({ data: "" });
    api.getClassesReferencingThisClass.mockResolvedValue({ data: {} });
});

afterEach(() => {
    editorState.reset();
    unmount(mounted);
    target.remove();
    vi.clearAllMocks();
    vi.unstubAllGlobals();
});

test.each([
    {
        name: "classDialog_replyOfAnEarlierOpening_isDropped",
        component: SHACLClassSpecificPopUp,
        props: { ...CLASS_PROPS, reactiveClass: NAMED },
        sdk: "getShaclRelatedToClass",
    },
    {
        name: "propertyDialog_replyOfAnEarlierOpening_isDropped",
        component: SHACLPropertySpecificDialog,
        props: PROPERTY_PROPS,
        sdk: "getAssociationShacl",
    },
])("$name", async ({ component, props, sdk }) => {
    let finishFirst;
    api[sdk]
        .mockReturnValueOnce(new Promise(resolve => (finishFirst = resolve)))
        .mockResolvedValueOnce({ data: MENTIONED_BY[sdk]("second.ttl") });
    const shown = mountDialog(component, props);
    const text = () => document.body.textContent;
    await vi.waitFor(() => expect(text()).toContain("Loading constraints"));

    shown.showDialog = false;
    flushSync();
    shown.showDialog = true;
    flushSync();
    await vi.waitFor(() => expect(text()).toContain("second.ttl"));
    finishFirst({ data: MENTIONED_BY[sdk]("first.ttl") });
    await new Promise(resolve => setTimeout(resolve, 0));
    flushSync();

    expect(text()).toContain("second.ttl");
    expect(text()).not.toContain("first.ttl");
});

test.each([
    {
        name: "classDialog_loadingThenFailing_saysSoInsteadOfNoFile",
        component: SHACLClassSpecificPopUp,
        props: { ...CLASS_PROPS, reactiveClass: NAMED },
        sdk: "getShaclRelatedToClass",
    },
    {
        name: "propertyDialog_loadingThenFailing_saysSoInsteadOfNoFile",
        component: SHACLPropertySpecificDialog,
        props: PROPERTY_PROPS,
        sdk: "getAssociationShacl",
    },
])("$name", async ({ component, props, sdk }) => {
    let finish;
    api[sdk].mockReturnValue(new Promise(resolve => (finish = resolve)));
    mountDialog(component, props);
    const text = () => document.body.textContent;

    await vi.waitFor(() => expect(text()).toContain("Loading constraints"));
    expect(text()).not.toContain("No constraints file mentions");

    finish({ error: { status: 500 } });
    await vi.waitFor(() =>
        expect(text()).toContain("The constraints could not be loaded."),
    );
    expect(text()).not.toContain("No constraints file mentions");
    expect(text()).not.toContain("Loading constraints");
});

test("propertyDialog_unsavedProperty_saysThatItCouldNotBeLoaded", async () => {
    mountDialog(SHACLPropertySpecificDialog, {
        ...PROPERTY_PROPS,
        property: { ...NAMED, uuid: { value: null } },
    });

    await vi.waitFor(() =>
        expect(document.body.textContent).toContain(
            "The constraints could not be loaded.",
        ),
    );
    expect(api.getAssociationShacl).not.toHaveBeenCalled();
});

test.each([
    {
        name: "classDialog_fileMentionsClass_linksFileAndShapeLines",
        component: SHACLClassSpecificPopUp,
        props: { ...CLASS_PROPS, reactiveClass: NAMED },
        sdk: "getShaclRelatedToClass",
        data: {
            files: [
                {
                    ...FILE,
                    nodeShapes: [
                        { ...SHAPE, id: "http://ex/A", line: 3 },
                        { ...SHAPE, id: "urn:ex:B", line: 5 },
                    ],
                    propertyShapes: [
                        { label: "r", propertyShapes: [SHAPE, ANONYMOUS] },
                    ],
                    derivedPropertyShapes: [],
                },
            ],
            generated: { nodeShapes: [], propertyShapes: [] },
        },
        hrefs: [
            "/shacl?file=f1",
            "/shacl?file=f1&line=3",
            "/shacl?file=f1&line=5",
            "/shacl?file=f1&line=12",
        ],
    },
    {
        name: "propertyDialog_fileMentionsProperty_linksFileAndShapeLines",
        component: SHACLPropertySpecificDialog,
        props: PROPERTY_PROPS,
        sdk: "getAssociationShacl",
        data: {
            files: [{ ...FILE, propertyShapes: [SHAPE, ANONYMOUS] }],
            generated: [],
        },
        hrefs: ["/shacl?file=f1", "/shacl?file=f1&line=12"],
    },
])("$name", async ({ component, props, sdk, data, hrefs }) => {
    api[sdk].mockResolvedValue({ data });
    mountDialog(component, props);

    const links = () => [
        ...document.querySelectorAll("a[data-constraints-file]"),
    ];
    await vi.waitFor(() => expect(links()).toHaveLength(hrefs.length));
    expect(links().map(link => link.getAttribute("href"))).toEqual(hrefs);

    links().at(-1).click();
    await vi.waitFor(() => expect(goto).toHaveBeenCalledWith(hrefs.at(-1)));
    expect(activate).toHaveBeenCalledWith("ws");
});

test("classDialog_mergedClassSelected_listsReferencesToItsOwnClass", async () => {
    selectMergedClass();
    api.getShaclRelatedToClass.mockResolvedValue({
        data: MENTIONED_BY.getShaclRelatedToClass("EQ.ttl"),
    });
    api.getClassesReferencingThisClass.mockImplementation(
        answerForClass({
            classesReferencingThisClass: {
                associations: [{ uuid: "c2", label: "Referencing" }],
            },
        }),
    );

    mountDialog(SHACLClassSpecificPopUp, {
        ...CLASS_PROPS,
        reactiveClass: { ...NAMED, uuid: { value: "c1" } },
    });

    await vi.waitFor(() =>
        expect(document.body.textContent).toContain("Referencing"),
    );
});

test.each([
    { property: "attribute", sdk: "getAttributeShacl", row: 0 },
    { property: "association", sdk: "getAssociationShacl", row: 1 },
])(
    "propertyDialog_mergedClassSelected_loadsFromTheClassEditorsSchema ($property)",
    async ({ sdk, row }) => {
        selectMergedClass();
        api[sdk].mockImplementation(
            answerForClass(MENTIONED_BY.getAssociationShacl("EQ.ttl")),
        );
        mountDialog(ClassEditor, { ...CLASS_PROPS, classUuid: "c1" });
        const buttons = () =>
            target.querySelectorAll(
                "[title='View Property Constraints (SHACL)']",
            );
        await vi.waitFor(() => expect(buttons()).toHaveLength(2));

        buttons()[row].click();

        await vi.waitFor(() =>
            expect(document.body.textContent).toContain("EQ.ttl"),
        );
    },
);
