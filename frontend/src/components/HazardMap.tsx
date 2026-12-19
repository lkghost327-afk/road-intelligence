import React, { useEffect, useRef } from 'react';
import * as maplibregl from 'maplibre-gl';
import 'maplibre-gl/dist/maplibre-gl.css';
import type { Hazard } from '../types';

interface HazardMapProps {
  hazards: Hazard[];
  selectedHazard: Hazard | null;
  onSelectHazard: (hazard: Hazard) => void;
}

const getCategoryColor = (category?: string, score?: number): string => {
  if (category === 'CRITICAL' || (score !== undefined && score >= 85)) return '#EF4444';
  if (category === 'HIGH' || (score !== undefined && score >= 70)) return '#F97316';
  if (category === 'MODERATE' || (score !== undefined && score >= 50)) return '#EAB308';
  return '#10B981';
};

export const HazardMap: React.FC<HazardMapProps> = ({
  hazards,
  selectedHazard,
  onSelectHazard,
}) => {
  const mapContainerRef = useRef<HTMLDivElement>(null);
  const mapRef = useRef<maplibregl.Map | null>(null);
  const markersRef = useRef<maplibregl.Marker[]>([]);

  // Initialize Map
  useEffect(() => {
    if (!mapContainerRef.current) return;

    // Default center on first hazard or Bangalore coordinates
    const defaultCenter: [number, number] = hazards.length > 0
      ? [hazards[0].lon, hazards[0].lat]
      : [77.5946, 12.9716];

    try {
      const map = new maplibregl.Map({
        container: mapContainerRef.current,
        style: 'https://basemaps.cartocdn.com/gl/voyager-gl-style/style.json?key=cb1_525r_1_5abd508c965ce4cecbe69c62',
        center: defaultCenter,
        zoom: 13,
        pitch: 35, // 3D Driving Perspective
      });

      map.addControl(new maplibregl.NavigationControl(), 'top-right');
      mapRef.current = map;
    } catch (e) {
      console.warn('MapLibre GL initialization notice:', e);
    }

    return () => {
      if (mapRef.current) {
        mapRef.current.remove();
        mapRef.current = null;
      }
    };
  }, []);

  // Update markers when hazards change
  useEffect(() => {
    if (!mapRef.current) return;

    // Clear old markers
    markersRef.current.forEach((m) => m.remove());
    markersRef.current = [];

    const currentMap = mapRef.current;
    if (!currentMap) return;

    hazards.forEach((h) => {
      if (!h.lat || !h.lon) return;

      const color = getCategoryColor(h.risk_category, h.risk_score);
      const isVerified = h.status === 'VERIFIED';

      // Create custom DOM marker element
      const el = document.createElement('div');
      el.className = 'hazard-map-marker cursor-pointer group relative';
      el.innerHTML = `
        <div style="
          background-color: ${color};
          width: 28px;
          height: 28px;
          border-radius: 50%;
          border: 2px solid ${isVerified ? '#ffffff' : '#94a3b8'};
          box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.4), 0 0 12px ${color}80;
          display: flex;
          align-items: center;
          justify-content: center;
          color: white;
          font-size: 11px;
          font-weight: bold;
        ">
          ${h.risk_score !== undefined && h.risk_score !== null ? h.risk_score : '?'}
        </div>
      `;

      el.addEventListener('click', () => {
        onSelectHazard(h);
      });

      const popupHtml = `
        <div style="font-family: sans-serif; padding: 6px; color: #1e293b;">
          <div style="font-weight: bold; font-size: 14px; text-transform: uppercase;">${h.type.replace('_', ' ')}</div>
          <div style="font-size: 12px; margin-top: 4px;">
            Status: <span style="font-weight: 600; color: ${isVerified ? '#10B981' : '#64748b'};">${h.status}</span>
          </div>
          <div style="font-size: 12px;">Reports: <b>${h.report_count}</b> (Avg Conf: ${(h.average_confidence * 100).toFixed(0)}%)</div>
          <div style="font-size: 12px;">Risk Score: <b style="color: ${color};">${h.risk_score ?? 'N/A'}/100</b> (${h.risk_category ?? 'UNSCORED'})</div>
        </div>
      `;

      const popup = new maplibregl.Popup({ offset: 18 }).setHTML(popupHtml);

      const marker = new maplibregl.Marker({ element: el })
        .setLngLat([h.lon, h.lat])
        .setPopup(popup)
        .addTo(currentMap);

      markersRef.current.push(marker);
    });

    // If hazards exist, fit bounds
    if (hazards.length > 0 && mapRef.current) {
      const bounds = new maplibregl.LngLatBounds();
      hazards.forEach((h) => bounds.extend([h.lon, h.lat]));
      mapRef.current.fitBounds(bounds, { padding: 60, maxZoom: 15 });
    }
  }, [hazards, onSelectHazard]);

  // Pan to selected hazard
  useEffect(() => {
    if (selectedHazard && mapRef.current && selectedHazard.lat && selectedHazard.lon) {
      mapRef.current.flyTo({
        center: [selectedHazard.lon, selectedHazard.lat],
        zoom: 16,
        essential: true,
      });
    }
  }, [selectedHazard]);

  return (
    <div className="relative w-full h-[520px] rounded-xl overflow-hidden border border-slate-800 shadow-xl bg-slate-950">
      <div ref={mapContainerRef} className="w-full h-full" />

      {/* Map Legend */}
      <div className="absolute bottom-4 left-4 bg-slate-900/90 backdrop-blur-md border border-slate-800 p-3 rounded-lg shadow-lg text-xs space-y-2 z-10">
        <p className="font-semibold text-slate-300">Risk Severity Level</p>
        <div className="flex items-center space-x-2">
          <span className="w-3 h-3 rounded-full bg-rose-500 border border-white"></span>
          <span className="text-slate-300">Critical (≥ 85)</span>
        </div>
        <div className="flex items-center space-x-2">
          <span className="w-3 h-3 rounded-full bg-orange-500 border border-white"></span>
          <span className="text-slate-300">High (70 - 84)</span>
        </div>
        <div className="flex items-center space-x-2">
          <span className="w-3 h-3 rounded-full bg-amber-400 border border-white"></span>
          <span className="text-slate-300">Moderate (50 - 69)</span>
        </div>
        <div className="flex items-center space-x-2">
          <span className="w-3 h-3 rounded-full bg-emerald-500 border border-white"></span>
          <span className="text-slate-300">Low (&lt; 50)</span>
        </div>
        <div className="pt-1 border-t border-slate-800 flex items-center space-x-3 text-[11px] text-slate-400">
          <span className="flex items-center space-x-1">
            <span className="w-2 h-2 rounded-full border-2 border-white inline-block"></span>
            <span>Verified</span>
          </span>
          <span className="flex items-center space-x-1">
            <span className="w-2 h-2 rounded-full border border-slate-500 inline-block"></span>
            <span>Unverified</span>
          </span>
        </div>
      </div>
    </div>
  );
};
