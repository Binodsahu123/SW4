#include "kiwi_developer_activity_metrics_api.h"

#include <sstream>

namespace swift::extension::apis {

KiwiDeveloperActivityMetricsApi& KiwiDeveloperActivityMetricsApi::GetInstance() {
    static KiwiDeveloperActivityMetricsApi* instance = new KiwiDeveloperActivityMetricsApi();
    return *instance;
}

void KiwiDeveloperActivityMetricsApi::RecordActivity(const std::string& extensionId, const std::string& apiName, const std::string& activityType, int64_t timeMs) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_activities.push_back(ActivityLogEntry{extensionId, apiName, activityType, timeMs});
    while (m_activities.size() > 500) m_activities.pop_front();
}

std::string KiwiDeveloperActivityMetricsApi::GetActivityJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::ostringstream oss;
    oss << "[";
    bool first = true;
    for (const auto& a : m_activities) {
        if (extensionId.empty() || a.extensionId == extensionId) {
            if (!first) oss << ",";
            first = false;
            oss << "{\"extensionId\":\"" << a.extensionId
                << "\",\"apiCall\":\"" << a.apiName
                << "\",\"activityType\":\"" << a.activityType
                << "\",\"time\":" << a.timeMs << "}";
        }
    }
    oss << "]";
    return oss.str();
}

void KiwiDeveloperActivityMetricsApi::RecordMetricCount(const std::string& metricName, int64_t value) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_metrics[metricName] += value;
}

int64_t KiwiDeveloperActivityMetricsApi::GetMetricCount(const std::string& metricName) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_metrics.find(metricName);
    return it == m_metrics.end() ? 0 : it->second;
}

}  // namespace swift::extension::apis
