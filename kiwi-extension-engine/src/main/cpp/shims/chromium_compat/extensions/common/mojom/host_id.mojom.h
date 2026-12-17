#pragma once
#include <string>
namespace extensions::mojom {
struct HostID {
  enum HostType {
    kExtensions = 0,
    kWebUi = 1,
    kMaxValue = kWebUi,
  };
  HostID() = default;
  HostID(HostType type, std::string id) : type(type), id(std::move(id)) {}
  HostType type = kExtensions;
  std::string id;
  bool operator==(const HostID& o) const { return type == o.type && id == o.id; }
  bool operator!=(const HostID& o) const { return !(*this == o); }
  bool operator<(const HostID& o) const {
    return type != o.type ? type < o.type : id < o.id;
  }
};
}  // namespace extensions::mojom
