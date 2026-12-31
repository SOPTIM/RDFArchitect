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

/**
 * The pending question which package the superclasses of an extension go into.
 * It is asked from inside a context menu, which is torn down when the menu
 * closes, so the dialog is rendered once outside of it and driven through this
 * state.
 */
export const corePackageRequest = $state({
    open: false,
    props: null,
    resolve: null,
});

/**
 * Asks which package the new superclasses go into.
 *
 * @param {Object} props the props of the dialog
 * @returns {Promise<{superClassPackage: string|null}|null>} the package IRI, null for the default package, or null instead of an object when cancelled
 */
export function askForCorePackage(props) {
    corePackageRequest.resolve?.(null);
    return new Promise(resolve => {
        corePackageRequest.props = props;
        corePackageRequest.resolve = resolve;
        corePackageRequest.open = true;
    });
}

/**
 * Answers the pending question and closes it.
 *
 * @param {{superClassPackage: string|null}|null} choice the package, or null to cancel
 */
export function answerCorePackageRequest(choice) {
    const resolve = corePackageRequest.resolve;
    corePackageRequest.resolve = null;
    corePackageRequest.open = false;
    resolve?.(choice);
}
