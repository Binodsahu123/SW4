#ifndef SWIFT_EXTENSION_CORE_APIS_KIWI_DEVELOPER_ACTIVITY_METRICS_API_H
#define SWIFT_EXTENSION_CORE_APIS_KIWI_DEVELOPER_ACTIVITY_METRICS_API_H

#include <cstdint>
#include <deque>
#include <mutex>
#include <string>
#include <unordered_map>

namespace swift::extension::apis {

/**
 * Kiwi Browser `activity_log_private`, `developer_private`, `metrics_private`,
 * and `module` C++17 core.
 */
struct ActivityLogEntry {
    std::string extensionId;
    std::string apiName;
    std::string activityType;
    int64_t timeMs = 0;
};

class KiwiDeveloperActivityMetricsApi {
public:
    static KiwiDeveloperActivityMetricsApi& GetInstance();
    void RecordActivity(const std::string& extensionId, const std::string& apiName, const std::string& activityType, int64_t timeMs);
    std::string GetActivityJson(const std::string& extensionId) const;
    void RecordMetricCount(const std::string& metricName, int64_t value);
    int64_t GetMetricCount(const std::string& metricName) const;

private:
    KiwiDeveloperActivityMetricsApi() = default;
    mutable std::mutex m_mutex;
    std::deque<ActivityLogEntry> m_activities;
    std::unordered_map<std::string, int64_t> m_metrics;
};

}  // namespace swift::extension::apis

#endif
