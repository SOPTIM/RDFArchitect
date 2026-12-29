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

import { describe, expect, test } from "vitest";

import { ReactiveAttribute } from "$lib/models/reactive/models/reactive-attribute.svelte.js";
import { ReactiveClass } from "$lib/models/reactive/models/reactive-class.svelte.js";
import { adoptUnsavedClassChanges } from "$lib/models/reactive/utils/adopt-model-changes-utils.js";
import { rememberSentValues } from "$lib/models/reactive/utils/remember-sent-values.js";

const ATTRIBUTE = {
    uuid: "7c9e6679-7425-40de-944b-e07fc1f90ae7",
    label: "rating",
    namespace: "http://example.org#",
    stereotypes: ["attribute"],
};

function createClass({ stereotypes = [], attributes = [], comment = null }) {
    return new ReactiveClass(
        "0f5c8e1a-3b7d-4c2e-9a61-2d4b8f7e9c10",
        "http://example.org#",
        "Breaker",
        null,
        null,
        comment,
        stereotypes,
        attributes,
        [],
        [],
        () => undefined,
        { classes: [], namespaces: [], datatypes: [] },
    );
}

/** Edits the class, sends it, edits it again during the save, and loads what the backend has. */
function saveAndReload(cls, { editDuringSave, saved }) {
    const markSentValuesAsSaved = rememberSentValues(cls);
    editDuringSave();
    markSentValuesAsSaved();
    return adoptUnsavedClassChanges(createClass(saved), cls);
}

describe("editing a class while it is saved", () => {
    test("rememberSentValues_stereotypeRenamedAndCommentTypedLater_keepsOneStereotype", () => {
        const cls = createClass({ stereotypes: ["old"] });
        cls.stereotypes.values[0].value = "new";

        const reloaded = saveAndReload(cls, {
            editDuringSave: () => (cls.comment.value = "typed later"),
            saved: { stereotypes: ["new"] },
        });

        expect(reloaded.stereotypes.getPlainObject()).toEqual(["new"]);
        expect(reloaded.stereotypes.isModified).toBe(false);
        expect(reloaded.comment.isModified).toBe(true);
    });

    test("rememberSentValues_newStereotypeRemovedLater_staysRemoved", () => {
        const cls = createClass({});
        cls.stereotypes.append("new");

        const reloaded = saveAndReload(cls, {
            editDuringSave: () =>
                cls.stereotypes.markForRemoval(cls.stereotypes.values[0]),
            saved: { stereotypes: ["new"] },
        });

        expect(reloaded.stereotypes.values).toHaveLength(0);
        expect(reloaded.stereotypes.isModified).toBe(true);
    });

    test("rememberSentValues_removedAttributeRestoredLater_isThereAgain", () => {
        const cls = createClass({ attributes: [ATTRIBUTE] });
        const [attribute] = cls.attributes.values;
        cls.attributes.markForRemoval(attribute);

        const reloaded = saveAndReload(cls, {
            editDuringSave: () => cls.attributes.restore(attribute),
            saved: { attributes: [] },
        });

        expect(reloaded.attributes.getPlainObject()).toEqual([
            expect.objectContaining(ATTRIBUTE),
        ]);
        expect(reloaded.attributes.isModified).toBe(true);
    });

    test("adoptUnsavedClassChanges_attributeAddedInOpenDialog_canStillBeRemoved", () => {
        const cls = createClass({});
        const added = new ReactiveAttribute({ label: "added" });

        const reloaded = saveAndReload(cls, {
            editDuringSave: () => cls.attributes.appendClass(added),
            saved: {},
        });
        reloaded.attributes.remove(added, true);

        expect(reloaded.attributes.values).toHaveLength(0);
    });

    test("adoptUnsavedClassChanges_attributeEditedInOpenDialog_canStillBeDiscarded", () => {
        const cls = createClass({ attributes: [ATTRIBUTE] });
        const [attribute] = cls.attributes.values;

        const reloaded = saveAndReload(cls, {
            editDuringSave: () => (attribute.label.value = "edited"),
            saved: { attributes: [ATTRIBUTE] },
        });
        expect(reloaded.attributes.values[0].label.value).toBe("edited");
        attribute.reset();

        expect(reloaded.attributes.values[0].label.value).toBe("rating");
        expect(reloaded.isModified).toBe(false);
    });

    test("rememberSentValues_attributeSavedInDialogLater_staysSaved", () => {
        const cls = createClass({ attributes: [ATTRIBUTE] });
        const [attribute] = cls.attributes.values;
        const markSentValuesAsSaved = rememberSentValues(cls);
        attribute.label.value = "saved later";
        attribute.save();

        markSentValuesAsSaved();

        expect(attribute.isModified).toBe(false);
    });

    test("rememberSentValues_reloadedDuringTheSave_keepsOneStereotype", () => {
        const cls = createClass({});
        cls.stereotypes.append("");
        cls.stereotypes.values[0].value = "new";
        const markSentValuesAsSaved = rememberSentValues(cls);
        const reloaded = adoptUnsavedClassChanges(createClass({}), cls);

        markSentValuesAsSaved();
        const saved = adoptUnsavedClassChanges(
            createClass({ stereotypes: ["new"] }),
            reloaded,
        );

        expect(saved.stereotypes.getPlainObject()).toEqual(["new"]);
    });
});
