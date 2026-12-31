import path from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../..');
const cgmesRdfs = path.join(repoRoot, 'external/entsoe/CGMES-AP/CGMES/RDFS');

/**
 * CGMES 3.0 RDFS files from the ENTSO-E CGMES-AP submodule, keyed by the schema name the scenes
 * give them.
 */
export const CGMES = {
  DiagramLayout: path.join(cgmesRdfs, '61970-600-2_DiagramLayout-AP-Voc-RDFS2020.rdf'),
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

const cgmes2415Rdfs = path.join(repoRoot, 'external/entsoe/cgmes-v2-4/CGMES/Original/RDFS');

/**
 * CGMES 2.4.15 RDFS files from the ENTSO-E cgmes-v2-4 submodule, keyed by the schema name the
 * scenes give them.
 */
export const CGMES_2_4_15 = {
  Equipment: path.join(cgmes2415Rdfs, 'EquipmentProfileCoreRDFSAugmented-v2_4_15-4Sep2020.rdf'),
};

const cgmesShacl = path.join(repoRoot, 'external/entsoe/CGMES-AP/CGMES/SHACL');

/** CGMES 3.0 SHACL files from the ENTSO-E CGMES-AP submodule. */
export const CGMES_SHACL = {
  EquipmentSimple: path.join(cgmesShacl, '61970-600-2_Equipment-AP-Con-Simple-SHACL.ttl'),
  EquipmentComplex: path.join(cgmesShacl, '61970-301_Equipment-AP-Con-Complex-SHACL.ttl'),
  TopologyInverse: path.join(
    cgmesShacl,
    '61970-600-2_Topology-AP-Con-Complex-InverseAssociation-SHACL.ttl',
  ),
  TopologySimple: path.join(cgmesShacl, '61970-600-2_Topology-AP-Con-Simple-SHACL.ttl'),
};

const cgmesProf = path.join(repoRoot, 'external/entsoe/CGMES-AP/CGMES/PROF');

/** CGMES 3.0 PROF files from the ENTSO-E CGMES-AP submodule. */
export const CGMES_PROF = {
  Equipment: path.join(cgmesProf, 'CGMES-EQ-PROF.rdf'),
  Topology: path.join(cgmesProf, 'CGMES-TP-PROF.rdf'),
};
