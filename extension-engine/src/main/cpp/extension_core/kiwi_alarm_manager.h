#ifndef SWIFT_EXTENSION_CORE_KIWI_ALARM_MANAGER_H
#define SWIFT_EXTENSION_CORE_KIWI_ALARM_MANAGER_H

#include <cstdint>
#include <mutex>
#include <optional>
#include <string>
#include <unordered_map>
#include <vector>

namespace swift::extension {

/**
 * Native C++17 mirror of Kiwi/Chromium `extensions::alarms_api_constants`
 * and `extensions::AlarmManager` (`extensions/browser/api/alarms/`).
 */
struct KiwiAlarmConstants {
    static constexpr double kDevDelayMinimumMinutes = 0.016667;   // ~1s
    static constexpr double kReleaseDelayMinimumMinutes = 1.0;    // 60s
    static constexpr double kDefaultMinPollPeriodMs = 86400000.0; // 1 day
    static constexpr double kMsPerMinute = 60000.0;
};

struct KiwiAlarmCreateInfo {
    bool hasWhen = false;
    double whenMs = 0.0;
    bool hasDelayInMinutes = false;
    double delayInMinutes = 0.0;
    bool hasPeriodInMinutes = false;
    double periodInMinutes = 0.0;
};

struct KiwiAlarmRecord {
    std::string name;
    double scheduledTimeMs = 0.0;
    bool hasPeriodInMinutes = false;
    double periodInMinutes = 0.0;
    double granularityMs = 0.0;
    double minimumGranularityMs = 0.0;

    std::string ToJson() const;
};

struct KiwiAlarmValidationResult {
    bool valid = false;
    std::string error;
    std::vector<std::string> warnings;
};

class KiwiAlarmManager {
public:
    static KiwiAlarmManager& GetInstance();

    static KiwiAlarmValidationResult ValidateCreateInfo(
        const std::string& alarmName,
        const KiwiAlarmCreateInfo& info,
        bool isUnpacked);

    std::string CreateAlarm(
        const std::string& extensionId,
        const std::string& alarmName,
        const KiwiAlarmCreateInfo& info,
        bool isUnpacked,
        double nowMs);

    std::optional<KiwiAlarmRecord> GetAlarm(
        const std::string& extensionId,
        const std::string& alarmName) const;

    std::vector<KiwiAlarmRecord> GetAllAlarms(
        const std::string& extensionId) const;

    bool RemoveAlarm(
        const std::string& extensionId,
        const std::string& alarmName);

    bool RemoveAllAlarms(const std::string& extensionId);

    struct FiredAlarm {
        std::string extensionId;
        KiwiAlarmRecord alarm;
    };

    /**
     * Polls all alarms due at or before `nowMs`, advances repeating alarms
     * using Kiwi's phase-aligned `transpired_periods` formula, removes one-shot
     * alarms, and returns all fired alarms.
     */
    std::vector<FiredAlarm> PollDueAlarms(double nowMs);

    /**
     * Returns milliseconds until next scheduled alarm across all extensions,
     * or -1 if no alarms are scheduled.
     */
    int64_t ComputeNextPollDelayMs(double nowMs) const;

    std::string ExportExtensionAlarmsJson(const std::string& extensionId) const;
    void ImportExtensionAlarmsJson(
        const std::string& extensionId,
        const std::string& jsonArrayStr,
        bool isUnpacked);

    void ClearAll();

private:
    KiwiAlarmManager() = default;
    ~KiwiAlarmManager() = default;

    mutable std::mutex m_mutex;
    std::unordered_map<std::string, std::vector<KiwiAlarmRecord>> m_alarms;
    double m_lastPollTimeMs = 0.0;
};

}  // namespace swift::extension

#endif  // SWIFT_EXTENSION_CORE_KIWI_ALARM_MANAGER_H
