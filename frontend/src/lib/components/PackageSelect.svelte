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
    import ResourceSelect from "$lib/components/ResourceSelect.svelte";
    import { getPackageDisplayLabel } from "$lib/utils/package-label.js";

    /**
     * Selects a package from a list or takes it as typed text, see `ResourceSelect`. An empty
     * field stands for the default package.
     */
    let {
        /** The UUID of the package, null for the default package, or the typed text if it matches no package. */
        value,
        /** The packages to offer, each with `uuid`, `prefix` and `label`. */
        packages = [],
        /** Called with the UUID of the package, the typed text if it matches no package, or null for the default package. */
        callOnChange = () => {},
        placeholder = "default",
        ...rest
    } = $props();
</script>

<ResourceSelect
    {...rest}
    {value}
    {placeholder}
    resources={packages}
    getValue={pkg => pkg.uuid}
    getIri={pkg => (pkg.prefix ?? "") + pkg.label}
    getLabel={pkg => getPackageDisplayLabel(pkg.label)}
    {callOnChange}
/>
