// Mermaid's flowchart tooltips call selection.transition(), which d3-transition adds to d3-selection
// as a side effect of being imported. The Mermaid bundle does not import it, so it is loaded here.
import 'd3-transition';
