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

import SHACLNodeShapeEditor from "../../src/routes/shacl/shaclclassspecific/editors/SHACLNodeShapeEditor.svelte";
import SHACLPropertyShapeWrapperListEditor from "../../src/routes/shacl/shaclclassspecific/editors/SHACLPropertyShapeWrapperListEditor.svelte";
import { fake } from "../monaco/fakeMonaco.js";

let mounted;
let target;

async function show(component, props) {
    target = document.createElement("div");
    document.body.append(target);
    mounted = mount(component, { target, props });
    for (let tick = 0; tick < 5; tick += 1) {
        await Promise.resolve();
        flushSync();
    }
}

function wrappersWithShapes(count) {
    return [
        {
            label: "ACLineSegment.r",
            propertyShapes: Array.from({ length: count }, (_, index) => ({
                id: `http://example.com/shape${index}`,
                triples: `ex:shape${index} a sh:PropertyShape .\n`,
            })),
        },
    ];
}

vi.mock("$app/environment", () => ({ browser: true }));
vi.mock("$lib/monaco/monaco.js", () => ({
    loadMonaco: () => Promise.resolve(fake.api),
    TURTLE_LANGUAGE_ID: "turtle",
}));

beforeEach(() => {
    vi.spyOn(fake.api.editor, "create");
});

afterEach(() => {
    if (mounted) {
        unmount(mounted);
        mounted = undefined;
    }
    target?.remove();
    vi.restoreAllMocks();
});

test("SHACLPropertyShapeWrapperListEditor_readOnly_createsNoEditors", async () => {
    await show(SHACLPropertyShapeWrapperListEditor, {
        propertyShapesWrapperList: wrappersWithShapes(15),
        readOnly: true,
        expanded: true,
    });

    expect(fake.api.editor.create).not.toHaveBeenCalled();
    expect(target.querySelectorAll("pre")).toHaveLength(15);
});

test("SHACLPropertyShapeWrapperListEditor_editable_createsOneEditorPerShape", async () => {
    await show(SHACLPropertyShapeWrapperListEditor, {
        propertyShapesWrapperList: wrappersWithShapes(3),
        readOnly: false,
        expanded: true,
    });

    expect(fake.api.editor.create).toHaveBeenCalledTimes(3);
    expect(target.querySelectorAll("pre")).toHaveLength(0);
});

test("SHACLNodeShapeEditor_readOnly_createsNoEditors", async () => {
    await show(SHACLNodeShapeEditor, {
        nodeShapesList: [
            {
                id: "http://example.com/ACLineSegmentShape",
                triples: "ex:ACLineSegmentShape a sh:NodeShape .\n",
            },
        ],
        readOnly: true,
        expanded: true,
    });

    expect(fake.api.editor.create).not.toHaveBeenCalled();
    expect(target.querySelector("pre").textContent).toBe(
        "ex:ACLineSegmentShape a sh:NodeShape .",
    );
});
