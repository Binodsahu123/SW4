#include "kiwi_alarm_manager.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <sstream>

namespace swift::extension {

namespace {

constexpr const char* kBothRelativeAndAbsoluteTime =
    "Cannot set both when and delayInMinutes.";
constexpr const char* kNoScheduledTime =
    "Must set at least one of when, delayInMinutes, or periodInMinutes.";

std::string JsonEscape(const std::string& raw) {
    std::string out;
    out.reserve(raw.size() + 8);
    out.push_back('"');
    for (unsigned char c : raw) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", static_cast<unsigned int>(c));
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
                break;
        }
    }
    out.push_back('"');
    return out;
}

std::string FormatWarning(const char* tmpl, const std::string& alarmName) {
    std::string s(tmpl);
    size_t pos = s.find('*');
    if (pos != std::string::npos) {
        s.replace(pos, 1, alarmName);
    }
    return s;
}

}  // namespace

std::string KiwiAlarmRecord::ToJson() const {
    std::ostringstream oss;
    oss << "{\"name\":" << JsonEscape(name)
        << ",\"scheduledTime\":" << static_cast<int64_t>(std::llround(scheduledTimeMs));
    if (hasPeriodInMinutes) {
        oss << ",\"periodInMinutes\":" << periodInMinutes;
    }
    oss << "}";
    return oss.str();
}

KiwiAlarmManager& KiwiAlarmManager::GetInstance() {
    static KiwiAlarmManager* instance = new KiwiAlarmManager();
    return *instance;
}

KiwiAlarmValidationResult KiwiAlarmManager::ValidateCreateInfo(
    const std::string& alarmName,
    const KiwiAlarmCreateInfo& info,
    bool isUnpacked) {
    KiwiAlarmValidationResult result;
    if (info.hasDelayInMinutes && info.hasWhen) {
        result.error = kBothRelativeAndAbsoluteTime;
        return result;
    }
    if (!info.hasDelayInMinutes && !info.hasWhen && !info.hasPeriodInMinutes) {
        result.error = kNoScheduledTime;
        return result;
    }

    if (info.hasDelayInMinutes &&
        info.delayInMinutes < KiwiAlarmConstants::kReleaseDelayMinimumMinutes) {
        result.warnings.push_back(FormatWarning(
            isUnpacked
                ? "Alarm delay is less than minimum of 1 minutes. In released .crx, alarm \"*\" will fire in approximately 1 minutes."
                : "Alarm delay is less than minimum of 1 minutes. Alarm \"*\" will fire in approximately 1 minutes.",
            alarmName));
    }
    if (info.hasPeriodInMinutes &&
        info.periodInMinutes < KiwiAlarmConstants::kReleaseDelayMinimumMinutes) {
        result.warnings.push_back(FormatWarning(
            isUnpacked
                ? "Alarm period is less than minimum of 1 minutes. In released .crx, alarm \"*\" will fire approximately every 1 minutes."
                : "Alarm period is less than minimum of 1 minutes. Alarm \"*\" will fire approximately every 1 minutes.",
            alarmName));
    }
    result.valid = true;
    return result;
}

std::string KiwiAlarmManager::CreateAlarm(
    const std::string& extensionId,
    const std::string& alarmName,
    const KiwiAlarmCreateInfo& info,
    bool isUnpacked,
    double nowMs) {
    KiwiAlarmValidationResult val = ValidateCreateInfo(alarmName, info, isUnpacked);
    if (!val.valid) {
        std::ostringstream err;
        err << "{\"ok\":false,\"error\":" << JsonEscape(val.error) << "}";
        return err.str();
    }

    const double minMinutes = isUnpacked
        ? KiwiAlarmConstants::kDevDelayMinimumMinutes
        : KiwiAlarmConstants::kReleaseDelayMinimumMinutes;
    const double minGranularityMs = minMinutes * KiwiAlarmConstants::kMsPerMinute;

    KiwiAlarmRecord record;
    record.name = alarmName;
    record.minimumGranularityMs = minGranularityMs;

    if (info.hasWhen) {
        record.scheduledTimeMs = info.whenMs;
        record.granularityMs = info.whenMs - nowMs;
    } else {
        const double delayMinutes = info.hasDelayInMinutes
            ? info.delayInMinutes
            : info.periodInMinutes;
        const double delayMs = delayMinutes * KiwiAlarmConstants::kMsPerMinute;
        record.scheduledTimeMs = nowMs + delayMs;
        record.granularityMs = delayMs;
    }

    if (record.granularityMs < minGranularityMs) {
        record.granularityMs = minGranularityMs;
    }
    if (info.hasPeriodInMinutes) {
        record.hasPeriodInMinutes = true;
        record.periodInMinutes = info.periodInMinutes;
    }

    {
        std::lock_guard<std::mutex> lock(m_mutex);
        auto& list = m_alarms[extensionId];
        list.erase(
            std::remove_if(list.begin(), list.end(),
                           [&](const KiwiAlarmRecord& r) { return r.name == alarmName; }),
            list.end());
        list.push_back(record);
    }

    std::ostringstream oss;
    oss << "{\"ok\":true,\"alarm\":" << record.ToJson() << ",\"warnings\":[";
    for (size_t i = 0; i < val.warnings.size(); ++i) {
        if (i > 0) oss << ",";
        oss << JsonEscape(val.warnings[i]);
    }
    oss << "]}";
    return oss.str();
}

std::optional<KiwiAlarmRecord> KiwiAlarmManager::GetAlarm(
    const std::string& extensionId,
    const std::string& alarmName) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_alarms.find(extensionId);
    if (it == m_alarms.end()) return std::nullopt;
    for (const auto& r : it->second) {
        if (r.name == alarmName) return r;
    }
    return std::nullopt;
}

std::vector<KiwiAlarmRecord> KiwiAlarmManager::GetAllAlarms(
    const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_alarms.find(extensionId);
    if (it == m_alarms.end()) return {};
    return it->second;
}

bool KiwiAlarmManager::RemoveAlarm(
    const std::string& extensionId,
    const std::string& alarmName) {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_alarms.find(extensionId);
    if (it == m_alarms.end()) return false;
    auto& list = it->second;
    const size_t before = list.size();
    list.erase(
        std::remove_if(list.begin(), list.end(),
                       [&](const KiwiAlarmRecord& r) { return r.name == alarmName; }),
        list.end());
    const bool removed = list.size() < before;
    if (list.empty()) {
        m_alarms.erase(it);
    }
    return removed;
}

bool KiwiAlarmManager::RemoveAllAlarms(const std::string& extensionId) {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_alarms.erase(extensionId) > 0;
}

std::vector<KiwiAlarmManager::FiredAlarm> KiwiAlarmManager::PollDueAlarms(double nowMs) {
    std::vector<FiredAlarm> fired;
    std::lock_guard<std::mutex> lock(m_mutex);
    m_lastPollTimeMs = std::max(m_lastPollTimeMs, nowMs);

    for (auto extIt = m_alarms.begin(); extIt != m_alarms.end();) {
        auto& list = extIt->second;
        for (auto it = list.begin(); it != list.end();) {
            // Allow 1s jitter window matching Chromium/Kiwi AlarmManager::PollAlarms
            if (it->scheduledTimeMs <= nowMs + 1000.0) {
                fired.push_back(FiredAlarm{extIt->first, *it});
                if (it->hasPeriodInMinutes && it->periodInMinutes > 0.0) {
                    const double periodMs = it->periodInMinutes * KiwiAlarmConstants::kMsPerMinute;
                    int64_t transpired = 0;
                    if (m_lastPollTimeMs > it->scheduledTimeMs && periodMs > 0.0) {
                        transpired = static_cast<int64_t>(
                            (m_lastPollTimeMs - it->scheduledTimeMs) / periodMs);
                    }
                    it->scheduledTimeMs += periodMs * static_cast<double>(transpired + 1);
                    ++it;
                } else {
                    it = list.erase(it);
                }
            } else {
                ++it;
            }
        }
        if (list.empty()) {
            extIt = m_alarms.erase(extIt);
        } else {
            ++extIt;
        }
    }
    return fired;
}

int64_t KiwiAlarmManager::ComputeNextPollDelayMs(double nowMs) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    if (m_alarms.empty()) return -1;
    bool found = false;
    double soonestMs = 0.0;
    for (const auto& [extId, list] : m_alarms) {
        for (const auto& r : list) {
            if (!found || r.scheduledTimeMs < soonestMs) {
                soonestMs = r.scheduledTimeMs;
                found = true;
            }
        }
    }
    if (!found) return -1;
    const double delta = soonestMs - nowMs;
    return delta <= 0.0 ? 0 : static_cast<int64_t>(std::ceil(delta));
}

std::string KiwiAlarmManager::ExportExtensionAlarmsJson(const std::string& extensionId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_alarms.find(extensionId);
    if (it == m_alarms.end() || it->second.empty()) return "[]";
    std::ostringstream oss;
    oss << "[";
    for (size_t i = 0; i < it->second.size(); ++i) {
        if (i > 0) oss << ",";
        oss << it->second[i].ToJson();
    }
    oss << "]";
    return oss.str();
}

void KiwiAlarmManager::ImportExtensionAlarmsJson(
    const std::string& extensionId,
    const std::string& jsonArrayStr,
    bool isUnpacked) {
    if (extensionId.empty() || jsonArrayStr.empty()) return;
    const double minMinutes = isUnpacked
        ? KiwiAlarmConstants::kDevDelayMinimumMinutes
        : KiwiAlarmConstants::kReleaseDelayMinimumMinutes;
    const double minGranularityMs = minMinutes * KiwiAlarmConstants::kMsPerMinute;

    // Minimal bounded object-array parser for persisted `[{"name":...,"scheduledTime":...}]`
    std::vector<KiwiAlarmRecord> parsed;
    size_t pos = 0;
    while ((pos = jsonArrayStr.find('{', pos)) != std::string::npos) {
        size_t end = jsonArrayStr.find('}', pos);
        if (end == std::string::npos) break;
        const std::string obj = jsonArrayStr.substr(pos, end - pos + 1);
        pos = end + 1;

        KiwiAlarmRecord rec;
        rec.minimumGranularityMs = minGranularityMs;
        rec.granularityMs = minGranularityMs;

        auto extractStr = [&](const char* key) -> std::string {
            std::string k = std::string("\"") + key + "\":\"";
            size_t kp = obj.find(k);
            if (kp == std::string::npos) return "";
            size_t vs = kp + k.size();
            size_t ve = obj.find('"', vs);
            return ve == std::string::npos ? "" : obj.substr(vs, ve - vs);
        };
        auto extractNum = [&](const char* key, bool& found) -> double {
            std::string k = std::string("\"") + key + "\":";
            size_t kp = obj.find(k);
            if (kp == std::string::npos) { found = false; return 0.0; }
            found = true;
            return std::strtod(obj.c_str() + kp + k.size(), nullptr);
        };

        rec.name = extractStr("name");
        bool hasSched = false;
        rec.scheduledTimeMs = extractNum("scheduledTime", hasSched);
        if (!hasSched) continue;
        bool hasPeriod = false;
        double period = extractNum("periodInMinutes", hasPeriod);
        if (hasPeriod && period > 0.0) {
            rec.hasPeriodInMinutes = true;
            rec.periodInMinutes = period;
        }
        parsed.push_back(std::move(rec));
    }

    if (!parsed.empty()) {
        std::lock_guard<std::mutex> lock(m_mutex);
        m_alarms[extensionId] = std::move(parsed);
    }
}

void KiwiAlarmManager::ClearAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_alarms.clear();
    m_lastPollTimeMs = 0.0;
}

}  // namespace swift::extension
