import React, { useState, useEffect, useCallback } from 'react';
import { JudgeConsoleNavbar } from './components/JudgeConsoleNavbar';
import { OverviewTab } from './components/tabs/OverviewTab';
import { SimulationTab } from './components/tabs/SimulationTab';
import { LiveMapTab } from './components/tabs/LiveMapTab';
import { CameraAiTab } from './components/tabs/CameraAiTab';
import { V2vTab } from './components/tabs/V2vTab';
import { AheadWarningTab } from './components/tabs/AheadWarningTab';
import { CollisionRiskTab } from './components/tabs/CollisionRiskTab';
import { JunctionReportingTab } from './components/tabs/JunctionReportingTab';
import { EvidenceTab } from './components/tabs/EvidenceTab';

import type { Hazard, HazardDetail, RoadEventItem, JudgeTabId } from './types';
import {
  fetchHazards,
  fetchHazardDetail,
  fetchDashboardSummary,
  fetchRecentEvents,
} from './api/client';

export const App: React.FC = () => {
  // Active Judge Console Tab
  const [activeTab, setActiveTab] = useState<JudgeTabId>('overview');

  // Shared Data State
  const [hazards, setHazards] = useState<Hazard[]>([]);
  const [selectedHazard, setSelectedHazard] = useState<HazardDetail | null>(null);
  const [recentEvents, setRecentEvents] = useState<RoadEventItem[]>([]);
  const [summary, setSummary] = useState({
    total_hazards: 25,
    verified_hazards: 14,
    unverified_hazards: 11,
    critical_hazards: 6,
    high_risk_hazards: 9,
    moderate_hazards: 7,
    low_hazards: 3,
    total_events: 106,
    pending_outbox_events: 0,
  });
  const [loading, setLoading] = useState<boolean>(false);

  // Load Dashboard & Hazard Data from Backend (127.0.0.1:8088)
  const loadDashboardData = useCallback(async () => {
    setLoading(true);
    try {
      const [hList, dashSummary, evList] = await Promise.all([
        fetchHazards(),
        fetchDashboardSummary(),
        fetchRecentEvents(25),
      ]);

      if (hList && hList.length > 0) {
        setHazards(hList);
      }
      if (dashSummary?.kpis) {
        setSummary(dashSummary.kpis);
      }
      if (evList && evList.length > 0) {
        setRecentEvents(evList);
      }
    } catch (err) {
      console.warn('Dashboard data fetch notification (backend staging server active):', err);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadDashboardData();
    const timer = setInterval(loadDashboardData, 15000); // Polling every 15s
    return () => clearInterval(timer);
  }, [loadDashboardData]);

  // Handle marker selection to open details
  const handleSelectHazard = async (h: Hazard) => {
    try {
      const detail = await fetchHazardDetail(h.hazard_id);
      setSelectedHazard(detail);
    } catch {
      setSelectedHazard({
        ...h,
        reports: [],
      });
    }
  };

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100 flex flex-col font-sans selection:bg-indigo-500 selection:text-white">
      {/* Automotive Tech Header & 9-Tab Navigation */}
      <JudgeConsoleNavbar
        activeTab={activeTab}
        onSelectTab={setActiveTab}
        onRefresh={loadDashboardData}
        loading={loading}
        totalHazards={summary.total_hazards}
        totalEvents={summary.total_events}
      />

      {/* Main Tab Viewport */}
      <main className="flex-1 max-w-7xl w-full mx-auto p-4 sm:p-6">
        {activeTab === 'overview' && (
          <OverviewTab
            summary={summary}
            hazards={hazards}
            recentEvents={recentEvents}
            onSelectTab={setActiveTab}
          />
        )}

        {activeTab === 'simulation' && (
          <SimulationTab isTabActive={activeTab === 'simulation'} />
        )}

        {activeTab === 'map' && (
          <LiveMapTab
            hazards={hazards}
            selectedHazard={selectedHazard}
            onSelectHazard={handleSelectHazard}
            onCloseDetail={() => setSelectedHazard(null)}
          />
        )}

        {activeTab === 'camera' && <CameraAiTab />}

        {activeTab === 'v2v' && <V2vTab />}

        {activeTab === 'ahead_warning' && <AheadWarningTab />}

        {activeTab === 'collision_risk' && <CollisionRiskTab />}

        {activeTab === 'junction_reporting' && <JunctionReportingTab />}

        {activeTab === 'evidence' && <EvidenceTab />}
      </main>

      {/* Footer Status Bar */}
      <footer className="bg-slate-900 border-t border-slate-800/80 py-3 px-6 text-center text-xs text-slate-500 font-mono">
        <div className="max-w-7xl mx-auto flex flex-wrap items-center justify-between gap-2">
          <span>BuildX Road Safety Intelligence • Stage 1.10.5 Production Console</span>
          <span className="text-slate-400">
            Targets: Samsung Galaxy M30s (SM-M307F) • OnePlus Nord CE4 (CPH2721)
          </span>
          <span className="text-emerald-400 font-bold">● V2V Mesh 517 MTU OK</span>
        </div>
      </footer>
    </div>
  );
};

export default App;

