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
    import { Fa } from "svelte-fa";

    import {
        validateNamespacePrefixes,
        validateSchema,
    } from "$lib/api/generated/index.ts";
    import ButtonControl from "$lib/components/ButtonControl.svelte";
    import {
        countBySeverity,
        SEVERITY_KEYS,
        severityLabel,
        severityMeta,
        worstSeverity,
    } from "$lib/components/validation/validationIssues.js";
    import { toastStore } from "$lib/eventhandling/toastStore.svelte.js";
    import { forceReloadTrigger } from "$lib/sharedState.svelte.js";

    import NamespacesDialog from "./NamespacesDialog.svelte";
    import SchemaValidationFindingsDialog from "./SchemaValidationFindingsDialog.svelte";

    let {
        workspaceName,
        schemaName,
        cgmesVersion,
        /** Whether the namespace check applies, which only RDF/XML exports need. */
        isRdfXml = false,
    } = $props();

    const SCHEMA_RULE_LABEL = "Schema";

    let reportIssues = $state([]);
    let namespaceIssues = $state([]);
    let loading = $state(false);
    let failed = $state(false);
    let showFindingsDialog = $state(false);
    let showNamespacesDialog = $state(false);

    let schemaRequest = 0;
    let namespaceRequest = 0;

    const namespaceIris = $derived(
        namespaceIssues.map(issue => issue.resourceUri),
    );
    const issues = $derived(mergeExportIssues(reportIssues, namespaceIssues));
    const counts = $derived(countBySeverity(issues));
    const worstMeta = $derived(severityMeta(worstSeverity(issues)));
    const summary = $derived(
        SEVERITY_KEYS.filter(severity => counts[severity] > 0)
            .map(severity => {
                const name = severityLabel(severity, counts[severity]);
                return `${counts[severity]} ${name.toLowerCase()}`;
            })
            .join(", "),
    );

    // Loaded apart because they answer to different things: the media type cannot change what
    // the schema rules find, and the version cannot change which namespaces need a prefix.
    $effect(() => {
        forceReloadTrigger.subscribe();
        loadSchemaFindings(workspaceName, schemaName, cgmesVersion);
    });

    $effect(() => {
        forceReloadTrigger.subscribe();
        loadNamespaceFindings(workspaceName, schemaName, isRdfXml);
    });

    async function loadSchemaFindings(workspace, schema, version) {
        const request = ++schemaRequest;
        if (!workspace || !schema || !version) {
            reportIssues = [];
            failed = false;
            // A schema whose version is still being decided is on its way to being validated.
            loading = !!workspace && !!schema;
            return;
        }
        loading = true;
        const report = await validateSchema({
            path: {
                workspaceName: workspace,
                schemaName: schema,
                cgmesVersion: version,
            },
        }).catch(() => ({ error: true }));
        // Skips an answer that a later validation has already superseded, which also leaves its
        // "loading" alone.
        if (request !== schemaRequest) {
            return;
        }
        reportIssues = report.data?.issues ?? [];
        failed = !!report.error;
        loading = false;
    }

    async function loadNamespaceFindings(workspace, schema, withNamespaces) {
        const request = ++namespaceRequest;
        namespaceIssues = [];
        if (!workspace || !schema || !withNamespaces) {
            return;
        }
        const report = await validateNamespacePrefixes({
            path: { workspaceName: workspace, schemaName: schema },
        }).catch(() => ({ error: true }));
        if (request !== namespaceRequest) {
            return;
        }
        if (report.error) {
            toastStore.error(
                "Loading failed",
                `Could not check the namespace prefixes of "${schema}".`,
            );
            return;
        }
        namespaceIssues = report.data?.issues ?? [];
    }

    function mergeExportIssues(schemaIssues, prefixIssues) {
        const named = (schemaIssues ?? []).map(issue => ({
            ...issue,
            ruleLabel: issue.ruleLabel ?? SCHEMA_RULE_LABEL,
        }));
        return [...named, ...(prefixIssues ?? [])];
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
            class="text-default-text mt-3 flex flex-col gap-2 rounded border px-3 py-2 text-sm {worstMeta.card}"
            role="status"
            data-testid="schema-validation-hint"
        >
            <p class="flex items-center gap-2">
                <Fa
                    icon={worstMeta.icon}
                    class="shrink-0 {worstMeta.iconClass}"
                />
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
