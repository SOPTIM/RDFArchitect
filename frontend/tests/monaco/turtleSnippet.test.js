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
import { reactiveProps } from "./reactiveProps.svelte.js";

/** Resolves each `colorize` call when the test says so. */
const colorizing = vi.hoisted(() => []);

let mounted;
let target;

async function settle() {
    for (let tick = 0; tick < 5; tick += 1) {
        await Promise.resolve();
        flushSync();
    }
}

vi.mock("$app/environment", () => ({ browser: true }));
vi.mock("$lib/monaco/monaco.js", () => ({
    loadMonaco: () =>
        Promise.resolve({
            editor: {
                colorize: text =>
                    new Promise(resolve =>
                        colorizing.push(() => resolve(`<span>${text}</span>`)),
                    ),
            },
        }),
    TURTLE_LANGUAGE_ID: "turtle",
}));

afterEach(() => {
    unmount(mounted);
    target.remove();
});

test("TurtleSnippet_earlierColorizeFinishesLast_showsLatestText", async () => {
    const props = reactiveProps({ text: "ex:old ." });
    target = document.createElement("div");
    document.body.append(target);
    mounted = mount(TurtleSnippet, { target, props });
    await settle();
    const pre = () => target.querySelector("pre");
    expect(pre().textContent).toBe("ex:old .");

    props.text = "ex:new .";
    await settle();
    colorizing[1]();
    await settle();
    colorizing[0]();
    await settle();

    expect(pre().querySelector("span").textContent).toBe("ex:new .");
});
