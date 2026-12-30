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
import { afterEach, expect, test, vi } from "vitest";

import { editorState } from "../../src/lib/sharedState.svelte.js";
import SHACLClassSpecificPopUp from "../../src/routes/shacl/shaclclassspecific/SHACLClassSpecificPopUp.svelte";
import SHACLPropertySpecificDialog from "../../src/routes/shacl/SHACLPropertySpecificDialog.svelte";
import { reactiveProps } from "../monaco/reactiveProps.svelte.js";

const api = vi.hoisted(() => ({
    getShaclRelatedToClass: vi.fn(),
    getAssociationShacl: vi.fn(),
    getGeneratedShaclNamespacesAsString: vi.fn(),
    getClassesReferencingThisClass: vi.fn(),
}));
const goto = vi.hoisted(() => vi.fn());
const activate = vi.hoisted(() => vi.fn());

const SHAPE = { id: "http://ex/A.r-cardinality", line: 12, triples: "x" };
const ANONYMOUS = { id: "_:b0", line: null, triples: "y" };
const FILE = { fileId: "f1", fileName: "EQ.ttl", namespaces: "" };
const NAMED = { uuid: { value: "u1" }, label: { value: "A" } };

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
    api.getGeneratedShaclNamespacesAsString.mockResolvedValue({ data: "" });
    api.getClassesReferencingThisClass.mockResolvedValue({ data: {} });
    target = document.createElement("div");
    document.body.append(target);
    const shown = reactiveProps({ ...props, showDialog: true });
    mounted = mount(component, { target, props: shown });
    return shown;
}

vi.mock("$lib/api/generated/index.ts", () => api);
vi.mock("$app/navigation", () => ({ goto }));
vi.mock("$app/environment", () => ({ browser: false }));
vi.mock("$lib/workspaceState.svelte.js", () => ({
    workspaceState: { activate },
}));

afterEach(() => {
    unmount(mounted);
    target.remove();
    vi.clearAllMocks();
});

test.each([
    {
        name: "classDialog_replyOfAnEarlierOpening_isDropped",
        component: SHACLClassSpecificPopUp,
        props: { workspaceName: "ws", schemaName: "eq", reactiveClass: NAMED },
        sdk: "getShaclRelatedToClass",
    },
    {
        name: "propertyDialog_replyOfAnEarlierOpening_isDropped",
        component: SHACLPropertySpecificDialog,
        props: { property: NAMED, classUuidOverride: "c1" },
        sdk: "getAssociationShacl",
    },
])("$name", async ({ component, props, sdk }) => {
    editorState.selectedWorkspace.updateValue("ws");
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
        props: { workspaceName: "ws", schemaName: "eq", reactiveClass: NAMED },
        sdk: "getShaclRelatedToClass",
    },
    {
        name: "propertyDialog_loadingThenFailing_saysSoInsteadOfNoFile",
        component: SHACLPropertySpecificDialog,
        props: { property: NAMED, classUuidOverride: "c1" },
        sdk: "getAssociationShacl",
    },
])("$name", async ({ component, props, sdk }) => {
    editorState.selectedWorkspace.updateValue("ws");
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
    editorState.selectedWorkspace.updateValue("ws");
    mountDialog(SHACLPropertySpecificDialog, {
        property: { ...NAMED, uuid: { value: null } },
        classUuidOverride: "c1",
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
        props: { workspaceName: "ws", schemaName: "eq", reactiveClass: NAMED },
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
        props: { property: NAMED, classUuidOverride: "c1" },
        sdk: "getAssociationShacl",
        data: {
            files: [{ ...FILE, propertyShapes: [SHAPE, ANONYMOUS] }],
            generated: [],
        },
        hrefs: ["/shacl?file=f1", "/shacl?file=f1&line=12"],
    },
])("$name", async ({ component, props, sdk, data, hrefs }) => {
    editorState.selectedWorkspace.updateValue("ws");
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

test.each([
    {
        name: "classDialog_profileNamesAFile_marksOnlyThatFile",
        component: SHACLClassSpecificPopUp,
        props: { workspaceName: "ws", schemaName: "eq", reactiveClass: NAMED },
        sdk: "getShaclRelatedToClass",
    },
    {
        name: "propertyDialog_profileNamesAFile_marksOnlyThatFile",
        component: SHACLPropertySpecificDialog,
        props: { property: NAMED, classUuidOverride: "c1" },
        sdk: "getAssociationShacl",
    },
])("$name", async ({ component, props, sdk }) => {
    editorState.selectedWorkspace.updateValue("ws");
    editorState.selectedGraph.updateValue("eq");
    const data = MENTIONED_BY[sdk]("applies.ttl");
    const [group] = data.custom;
    data.custom = [
        { ...group, appliesVia: ["EQ", "SC"] },
        { ...group, fileId: "f2", fileName: "mentions.ttl", appliesVia: [] },
    ];
    api[sdk].mockResolvedValue({ data });
    mountDialog(component, props);

    const text = () => document.body.textContent;
    await vi.waitFor(() => expect(text()).toContain("mentions.ttl"));
    expect(text().match(/Applies to [^)]*\)/g)).toEqual([
        "Applies to eq (EQ, SC)",
    ]);
    expect(text().indexOf("Applies to")).toBeLessThan(
        text().indexOf("mentions.ttl"),
    );
});
