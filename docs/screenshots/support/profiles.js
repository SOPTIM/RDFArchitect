import path from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../..');
const cgmesRdfs = path.join(
  repoRoot,
  'external/entsoe-application-profiles-library/CGMES/CurrentRelease/RDFS',
);

/**
 * CGMES 3.0 RDFS files from the ENTSO-E submodule, keyed by the schema name the scenes give them.
 */
export const CGMES = {
  Equipment: path.join(cgmesRdfs, '61970-600-2_Equipment-AP-Voc-RDFS2020.rdf'),
  GeographicalLocation: path.join(
    cgmesRdfs,
    '61970-600-2_GeographicalLocation-AP-Voc-RDFS2020.rdf',
  ),
  Topology: path.join(cgmesRdfs, '61970-600-2_Topology-AP-Voc-RDFS2020.rdf'),
  SteadyStateHypothesis: path.join(
    cgmesRdfs,
    '61970-600-2_SteadyStateHypothesis-AP-Voc-RDFS2020.rdf',
  ),
};
