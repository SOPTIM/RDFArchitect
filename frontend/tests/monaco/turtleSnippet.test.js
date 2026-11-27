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

import TurtleSnippet from "../../src/lib/monaco/TurtleSnippet.svelte";
import { fake } from "./fakeMonaco.js";
import { reactiveProps } from "./reactiveProps.svelte.js";

let mounted;
let target;

async function settle() {
    for (let tick = 0; tick < 5; tick += 1) {
        await Promise.resolve();
        flushSync();
    }
}

function show(props) {
    target = document.createElement("div");
    document.body.append(target);
    mounted = mount(TurtleSnippet, { target, props });
    flushSync();
    return target.querySelector("pre");
}

vi.mock("$app/environment", () => ({ browser: true }));
vi.mock("$lib/monaco/monaco.js", () => ({
    loadMonaco: () => Promise.resolve(fake.api),
    TURTLE_LANGUAGE_ID: "turtle",
}));

afterEach(() => {
    if (mounted) {
        unmount(mounted);
        mounted = undefined;
    }
    target?.remove();
});

test("TurtleSnippet_beforeMonacoLoads_showsPlainText", () => {
    const pre = show({ text: "ex:a ex:b <c> .\n" });

    expect(pre.textContent).toBe("ex:a ex:b <c> .");
    expect(pre.querySelector("span")).toBeNull();
});

test("TurtleSnippet_afterMonacoLoads_showsColorizedText", async () => {
    show({ text: "ex:a ex:b <c> .\n" });
    await settle();

    const pre = target.querySelector("pre");
    expect(pre.querySelector("span.mtk1")).not.toBeNull();
    expect(pre.textContent).toBe("ex:a ex:b <c> .");
});

test("TurtleSnippet_textChanges_colorizesNewText", async () => {
    const props = reactiveProps({ text: "ex:a ex:b ex:c ." });
    show(props);
    await settle();

    props.text = "ex:d ex:e ex:f .";
    await settle();

    expect(target.querySelector("pre").textContent).toBe("ex:d ex:e ex:f .");
});
