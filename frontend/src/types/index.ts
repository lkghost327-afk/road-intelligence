export interface Hazard {
  hazard_id: string;
  type: string;
  lat: float;
  lon: float;
  status: 'NEW' | 'UNVERIFIED' | 'VERIFIED' | 'OUTDATED' | 'RESOLVED' | 'ARCHIVED';
  first_seen: string;
  last_seen: string;
  report_count: number;
  device_count: number;
  trip_count: number;
  average_confidence: number;
  gps_uncertainty_m?: number;
  bearing?: number;
  risk_score?: number;
  risk_category?: 'CRITICAL' | 'HIGH' | 'MODERATE' | 'LOW';
}

export type float = number;

export interface HazardReportDetail {
  order: number;
  created_at: string;
  event_id: string;
  confidence: number;
  gps_accuracy_m: number;
  bearing?: number;
  lat: number;
  lon: number;
}

export interface HazardDetail extends Hazard {
  reports: HazardReportDetail[];
  latest_score_components?: {
    confidence: number;
    density: number;
    recency: number;
    near_miss: number;
    exposure: number;
    severity: number;
  };
}

export interface HazardSummary {
  total_hazards: number;
  verified_hazards: number;
  unverified_hazards: number;
  critical_hazards: number;
  high_risk_hazards: number;
  moderate_hazards: number;
  low_hazards: number;
  hazard_types_count: Record<string, number>;
  recent_events_count: number;
}

export interface RoadEventItem {
  event_id: string;
  client_event_id?: string;
  event_type: string;
  confidence: number;
  lat: number;
  lon: number;
  gps_accuracy_m: number;
  bearing?: number;
  status: string;
  created_at: string;
  payload?: any;
}

export interface RoadSegment {
  segment_id: string;
  road_name: string;
  length_km: number;
  hazard_count: number;
  near_miss_count: number;
  hazard_density: number;
  near_miss_density: number;
  segment_score?: number;
  risk_category?: string;
}

export interface FilterState {
  type: string;
  status: string;
  category: string;
  search: string;
}

export interface AheadHazardItem {
  event_id: string;
  hazard_id?: string;
  type: string;
  latitude: number;
  longitude: number;
  severity: number;
  confidence: number;
  distance_ahead_m: number;
  lateral_offset_m: number;
  estimated_time_to_reach_s?: number;
  last_reported_at: string;
  verification_status: string;
  source: string;
  uncertainty_radius_m: number;
  is_diagnostic: boolean;
  is_simulated: boolean;
  alert_title: string;
  alert_message: string;
}

export interface AheadHazardsResponse {
  timestamp: string;
  vehicle_location: { latitude: number; longitude: number };
  heading_deg: number;
  speed_mps: number;
  lookahead_meters: number;
  corridor_half_width_m: number;
  disclaimer: string;
  hazards_ahead: AheadHazardItem[];
  count: number;
}

export interface AccidentHotspot {
  hotspot_id: string;
  latitude: number;
  longitude: number;
  observation_window_days: number;
  verified_accident_count: number;
  total_reports: number;
  independent_devices: number;
  severity_index: number;
  last_accident_at: string;
  confidence: number;
  label: string;
}

export interface RoadRiskHotspot {
  hotspot_id: string;
  latitude: number;
  longitude: number;
  risk_level: string;
  experimental_risk_score: number;
  hazard_count: number;
  near_miss_count: number;
  observation_window_days: number;
  independent_contributing_devices: number;
  last_observed_at: string;
  data_quality_index: number;
  label: string;
  disclaimer: string;
}

export interface HotspotsResponse {
  timestamp: string;
  accident_hotspots: AccidentHotspot[];
  road_risk_hotspots: RoadRiskHotspot[];
  summary: Record<string, any>;
}

export type JudgeTabId =
  | 'overview'
  | 'simulation'
  | 'map'
  | 'camera'
  | 'v2v'
  | 'ahead_warning'
  | 'collision_risk'
  | 'junction_reporting'
  | 'evidence';

export interface EvidenceRecord {
  testId: string;
  title: string;
  timestamp: string;
  device: string;
  environment: string;
  category: 'REAL DEVICE TEST' | 'CONTROLLED FIELD TEST' | 'SOFTWARE SIMULATION';
  scenario: string;
  expectedResult: string;
  observedResult: string;
  status: 'PASS' | 'FAIL' | 'UNVERIFIED';
  metrics: Record<string, string | number>;
  logSnippet: string;
  screenshotUrl?: string;
}


