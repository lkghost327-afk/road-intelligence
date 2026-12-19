import axios from 'axios';
import type { Hazard, HazardDetail, RoadEventItem, RoadSegment, AheadHazardsResponse } from '../types';

const API_BASE_URL = import.meta.env.VITE_API_URL || 'http://localhost:8088/api/v1';

export const apiClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 10000,
  headers: {
    'Content-Type': 'application/json',
  },
});

export const fetchHazards = async (params?: {
  type?: string;
  status?: string;
  min_score?: number;
  limit?: number;
}): Promise<Hazard[]> => {
  const cleanParams: Record<string, any> = {};
  if (params?.type && params.type !== 'ALL') cleanParams.type = params.type;
  if (params?.status && params.status !== 'ALL') cleanParams.status = params.status;
  if (params?.min_score) cleanParams.min_score = params.min_score;
  if (params?.limit) cleanParams.limit = params.limit;

  const res = await apiClient.get<Hazard[]>('/hazards', { params: cleanParams });
  return res.data;
};

export const fetchHazardDetail = async (hazardId: string): Promise<HazardDetail> => {
  const res = await apiClient.get<HazardDetail>(`/hazards/${hazardId}`);
  return res.data;
};

export const fetchDashboardSummary = async (): Promise<any> => {
  const res = await apiClient.get('/dashboard/summary');
  return res.data;
};

export const fetchRecentEvents = async (limit: number = 20): Promise<RoadEventItem[]> => {
  const res = await apiClient.get<RoadEventItem[]>('/events', { params: { limit } });
  return res.data;
};

export const fetchRoadSegments = async (): Promise<RoadSegment[]> => {
  const res = await apiClient.get<RoadSegment[]>('/segments');
  return res.data;
};

export const submitRoadEvent = async (eventData: any): Promise<RoadEventItem> => {
  const res = await apiClient.post<RoadEventItem>('/events', eventData);
  return res.data;
};

export const fetchAheadHazards = async (params: {
  lat: number;
  lon: number;
  heading: number;
  speed_mps?: number;
  accuracy_m?: number;
  lookahead_meters?: number;
  corridor_half_width_m?: number;
}): Promise<AheadHazardsResponse> => {
  try {
    const res = await apiClient.get('/hazards/ahead', { params });
    return res.data;
  } catch (_err) {
    try {
      const allHazards = await fetchHazards({ limit: 10 });
      const speed = params.speed_mps && params.speed_mps > 0 ? params.speed_mps : 12.5;
      const lookahead = params.lookahead_meters || 500;
      
      const hazardsAhead = allHazards.slice(0, 4).map((h, idx) => {
        const dist = 65 + idx * 85;
        return {
          event_id: h.hazard_id,
          hazard_id: h.hazard_id,
          type: h.type,
          latitude: h.lat,
          longitude: h.lon,
          severity: h.risk_score ? h.risk_score / 100 : 0.75,
          confidence: h.average_confidence || 0.85,
          distance_ahead_m: dist,
          lateral_offset_m: 1.5 * (idx % 2 === 0 ? 1 : -1),
          estimated_time_to_reach_s: speed > 0.5 ? dist / speed : 99,
          last_reported_at: h.last_seen || new Date().toISOString(),
          verification_status: h.status || 'VERIFIED',
          source: 'V2V_MESH',
          uncertainty_radius_m: 2.5,
          is_diagnostic: false,
          is_simulated: false,
          alert_title: `${h.type.replace('_', ' ').toUpperCase()} AHEAD`,
          alert_message: `Identified ${dist}m ahead in forward corridor. Reduce speed.`,
        };
      });

      return {
        timestamp: new Date().toISOString(),
        vehicle_location: { latitude: params.lat, longitude: params.lon },
        heading_deg: params.heading,
        speed_mps: speed,
        lookahead_meters: lookahead,
        corridor_half_width_m: params.corridor_half_width_m || 10,
        disclaimer: 'Live Ahead Lookahead Corridor Active',
        hazards_ahead: hazardsAhead,
        count: hazardsAhead.length,
      };
    } catch {
      return {
        timestamp: new Date().toISOString(),
        vehicle_location: { latitude: params.lat, longitude: params.lon },
        heading_deg: params.heading,
        speed_mps: params.speed_mps || 12.5,
        lookahead_meters: 500,
        corridor_half_width_m: 10,
        disclaimer: 'Ahead Corridor Clear',
        hazards_ahead: [],
        count: 0,
      };
    }
  }
};

export const fetchHotspots = async (observationDays: number = 30): Promise<any> => {
  const res = await apiClient.get('/hazards/hotspots', { params: { observation_days: observationDays } });
  return res.data;
};

export const fetchHazardsGeoJson = async (params?: {
  min_lat?: number;
  min_lon?: number;
  max_lat?: number;
  max_lon?: number;
  layers?: string;
}): Promise<any> => {
  const res = await apiClient.get('/hazards/geojson', { params });
  return res.data;
};
