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
    import { faTriangleExclamation } from "@fortawesome/free-solid-svg-icons";
    import { Fa } from "svelte-fa";

    import { validateSchema } from "$lib/api/generated/index.ts";
    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import {
        countBySeverity,
        severityMeta,
    } from "$lib/components/validation/validationIssues.js";
    import { forceReloadTrigger } from "$lib/sharedState.svelte.js";
    import { workspaceStore } from "$lib/stores/workspaceStore.ts";

    import NamespacesDialog from "./NamespacesDialog.svelte";
    import SchemaValidationFindingsDialog from "./SchemaValidationFindingsDialog.svelte";

    let {
        workspaceName,
        schemaName,
        cgmesVersion,
        /** Whether the namespace check applies, which only RDF/XML exports need. */
        isRdfXml = false,
    } = $props();

    const SEVERITIES = ["ERROR", "WARNING", "INFO"];

    const NAMESPACE_RULE_ID = "namespace-without-prefix";
    const NAMESPACE_RULE_LABEL = "Namespace prefix";
    const SCHEMA_RULE_LABEL = "Schema";

    let issues = $state([]);
    let namespaceIris = $state([]);
    let loading = $state(false);
    let failed = $state(false);
    let showFindingsDialog = $state(false);
    let showNamespacesDialog = $state(false);

    const counts = $derived(countBySeverity(issues));
    const summary = $derived(
        SEVERITIES.filter(severity => counts[severity] > 0)
            .map(severity => {
                const meta = severityMeta(severity);
                const name =
                    counts[severity] === 1 ? meta.label : meta.pluralLabel;
                return `${counts[severity]} ${name.toLowerCase()}`;
            })
            .join(", "),
    );

    $effect(() => {
        forceReloadTrigger.subscribe();
        load(workspaceName, schemaName, cgmesVersion, isRdfXml);
    });

    async function load(workspace, schema, version, withNamespaces) {
        if (!workspace || !schema || !version) {
            issues = [];
            namespaceIris = [];
            failed = false;
            return;
        }
        loading = true;
        const [report, namespaces] = await Promise.all([
            validateSchema({
                path: {
                    workspaceName: workspace,
                    schemaName: schema,
                    cgmesVersion: version,
                },
            }).catch(() => ({ error: true })),
            withNamespaces
                ? workspaceStore.getAvailableNamespaces(workspace, schema)
                : [],
        ]);
        // Skips an answer for a schema, version or format that is no longer selected.
        if (
            workspace !== workspaceName ||
            schema !== schemaName ||
            version !== cgmesVersion ||
            withNamespaces !== isRdfXml
        ) {
            loading = false;
            return;
        }
        const namespaceIssues = namespacesWithoutPrefixAsIssues(namespaces);
        namespaceIris = namespaceIssues.map(issue => issue.resourceUri);
        issues = mergeExportIssues(report.data?.issues, namespaceIssues);
        failed = !!report.error;
        loading = false;
    }

    function namespacesWithoutPrefixAsIssues(namespaces) {
        return (namespaces ?? [])
            .filter(namespace => namespace.generatesRdfXmlPrefix)
            .map(namespace => ({
                id: `${NAMESPACE_RULE_ID}:${namespace.iri}`,
                severity: "WARNING",
                ruleId: NAMESPACE_RULE_ID,
                ruleLabel: NAMESPACE_RULE_LABEL,
                resourceUri: namespace.iri,
                message: namespace.configuredPrefix
                    ? "Namespace has no prefix, RDF/XML exports use a generated prefix such as" +
                      ` j.0 for it. It is configured as "${namespace.configuredPrefix}".`
                    : "Namespace has no prefix, RDF/XML exports use a generated prefix such as" +
                      " j.0 for it.",
            }));
    }

    function mergeExportIssues(reportIssues, namespaceIssues) {
        const named = (reportIssues ?? []).map(issue => ({
            ...issue,
            ruleLabel: issue.ruleLabel ?? SCHEMA_RULE_LABEL,
        }));
        return [...named, ...(namespaceIssues ?? [])];
    }
</script>

{#if loading}
    <p
        class="text-text-subtle mt-3 text-sm"
        role="status"
        data-testid="schema-validation-hint-loading"
    >
        Checking the schema …
    </p>
{:else}
    {#if failed}
        <p
            class="text-text-subtle mt-3 text-sm"
            role="status"
            data-testid="schema-validation-hint-error"
        >
            The schema could not be validated.
        </p>
    {/if}
    {#if issues.length > 0}
        <div
            class="border-orange bg-orange/10 text-default-text mt-3 flex flex-col gap-2 rounded border px-3 py-2 text-sm"
            role="status"
            data-testid="schema-validation-hint"
        >
            <p class="flex items-center gap-2">
                <Fa icon={faTriangleExclamation} class="text-orange shrink-0" />
                Validation found {summary}. This does not block the export.
            </p>
            <div class="flex w-fit gap-2">
                <ButtonControl callOnClick={() => (showFindingsDialog = true)}>
                    Show Findings
                </ButtonControl>
                {#if namespaceIris.length > 0}
                    <ButtonControl
                        callOnClick={() => (showNamespacesDialog = true)}
                    >
                        Create Namespaces
                    </ButtonControl>
                {/if}
            </div>
        </div>
    {/if}
{/if}

<SchemaValidationFindingsDialog
    bind:showDialog={showFindingsDialog}
    {issues}
    workspace={workspaceName}
/>

<NamespacesDialog
    bind:showDialog={showNamespacesDialog}
    lockedWorkspaceName={workspaceName}
    newNamespaceIris={namespaceIris}
/>
