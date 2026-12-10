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

import { mount, unmount } from "svelte";
import { afterEach, expect, test, vi } from "vitest";

import { editorState } from "../../src/lib/sharedState.svelte.js";
import SHACLClassSpecificPopUp from "../../src/routes/shacl/shaclclassspecific/SHACLClassSpecificPopUp.svelte";
import SHACLPropertySpecificDialog from "../../src/routes/shacl/SHACLPropertySpecificDialog.svelte";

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

let mounted;
let target;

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
        name: "classDialog_fileMentionsClass_linksFileAndShapeLines",
        component: SHACLClassSpecificPopUp,
        props: { workspaceName: "ws", schemaName: "eq", reactiveClass: NAMED },
        sdk: "getShaclRelatedToClass",
        data: {
            custom: [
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
            custom: [{ ...FILE, propertyShapes: [SHAPE, ANONYMOUS] }],
            generated: [],
        },
        hrefs: ["/shacl?file=f1", "/shacl?file=f1&line=12"],
    },
])("$name", async ({ component, props, sdk, data, hrefs }) => {
    editorState.selectedWorkspace.updateValue("ws");
    api[sdk].mockResolvedValue({ data });
    api.getGeneratedShaclNamespacesAsString.mockResolvedValue({ data: "" });
    api.getClassesReferencingThisClass.mockResolvedValue({ data: {} });
    target = document.createElement("div");
    document.body.append(target);
    mounted = mount(component, {
        target,
        props: { ...props, showDialog: true },
    });

    const links = () => [
        ...document.querySelectorAll("a[data-constraints-file]"),
    ];
    await vi.waitFor(() => expect(links()).toHaveLength(hrefs.length));
    expect(links().map(link => link.getAttribute("href"))).toEqual(hrefs);

    links().at(-1).click();
    await vi.waitFor(() => expect(goto).toHaveBeenCalledWith(hrefs.at(-1)));
    expect(activate).toHaveBeenCalledWith("ws");
});
