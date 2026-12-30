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

import TurtleEditor from "../../src/lib/monaco/TurtleEditor.svelte";
import { fake } from "./fakeMonaco.js";
import { reactiveProps } from "./reactiveProps.svelte.js";
/** Lets a test hold Monaco back, as a slow network does. */
const loading = vi.hoisted(() => ({ ready: Promise.resolve() }));

let mounted;
let target;

async function settle() {
    for (let tick = 0; tick < 5; tick += 1) {
        await Promise.resolve();
        flushSync();
    }
}

async function showEditor(initial) {
    const props = reactiveProps(initial);
    target = document.createElement("div");
    document.body.append(target);
    mounted = mount(TurtleEditor, { target, props });
    await settle();
    return props;
}

vi.mock("$app/environment", () => ({ browser: true }));

vi.mock("$lib/monaco/monaco.js", () => ({
    loadMonaco: () => loading.ready.then(() => fake.api),
    TURTLE_LANGUAGE_ID: "turtle",
}));

afterEach(() => {
    unmount(mounted);
    target.remove();
    loading.ready = Promise.resolve();
});

test("reveal_loadedEditor_putsTheCursorOnTheLine", async () => {
    await showEditor({ value: "a\nb\nc\n", documentKey: 1 });

    await mounted.reveal(3);

    expect(fake.state.position).toEqual({ lineNumber: 3, column: 1 });
    expect(fake.state.revealedLine).toBe(3);
});

test("reveal_beforeMonacoLoaded_showsTheLineOnceTheTextIsIn", async () => {
    let finishLoading;
    loading.ready = new Promise(resolve => (finishLoading = resolve));
    await showEditor({ value: "a\nb\nc\n", documentKey: 1 });

    await mounted.reveal(2);
    finishLoading();
    await settle();

    expect(fake.state.model.getValue()).toBe("a\nb\nc\n");
    expect(fake.state.position).toEqual({ lineNumber: 2, column: 1 });
    expect(fake.state.revealedLine).toBe(2);
});

test("openDocument_mixedLineEndings_keepsValueAsGivenUntilEdited", async () => {
    const given = "\uFEFFa\r\nb\nc\n";
    const props = await showEditor({ value: "", documentKey: 1 });

    props.value = given;
    props.documentKey = 2;
    await settle();
    expect(props.value).toBe(given);

    const model = fake.state.model;
    model.pushEditOperations([], [{ text: `x${model.getValue()}` }]);
    await settle();
    expect(props.value).toBe("xa\nb\nc\n");

    model.undo();
    await settle();
    expect(props.value).toBe(given);
});

test("undo_afterTextArrivingAfterItsKey_keepsNewText", async () => {
    const props = await showEditor({ value: "one\n", documentKey: 1 });

    props.documentKey = 2;
    await settle();
    props.value = "two\n";
    await settle();
    fake.state.model.undo();
    await settle();

    expect(props.value).toBe("two\n");
});

test("edit_boundValue_readsTextFromModelOnce", async () => {
    const props = await showEditor({ value: "one\n", documentKey: 1 });
    const model = fake.state.model;
    const getValue = vi.spyOn(model, "getValue");

    model.pushEditOperations([], [{ text: "one two\n" }]);
    await settle();

    expect(props.value).toBe("one two\n");
    expect(getValue).toHaveBeenCalledTimes(1);
});

test("setValue_textTypedBeforeDiscard_showsItAgain", async () => {
    const props = await showEditor({ value: "one\n", documentKey: 1 });
    const model = fake.state.model;

    model.pushEditOperations([], [{ text: "typed\n" }]);
    await settle();
    props.value = "one\n";
    await settle();
    expect(model.getValue()).toBe("one\n");

    props.value = "typed\n";
    await settle();
    expect(model.getValue()).toBe("typed\n");
});
