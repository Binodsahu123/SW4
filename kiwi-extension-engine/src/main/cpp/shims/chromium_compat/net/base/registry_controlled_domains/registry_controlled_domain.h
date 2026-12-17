#pragma once
#include "base/strings/string_piece.h"
#include "url/gurl.h"
#include <string>

namespace net::registry_controlled_domains {
enum PrivateRegistryFilter { EXCLUDE_PRIVATE_REGISTRIES = 0, INCLUDE_PRIVATE_REGISTRIES = 1 };
enum UnknownRegistryFilter { EXCLUDE_UNKNOWN_REGISTRIES = 0, INCLUDE_UNKNOWN_REGISTRIES = 1 };
inline std::string GetDomainAndRegistry(const GURL& gurl, PrivateRegistryFilter /*filter*/) {
  const std::string& host = gurl.host();
  auto last_dot = host.rfind('.');
  if (last_dot == std::string::npos || last_dot == 0) return host;
  auto prev_dot = host.rfind('.', last_dot - 1);
  return (prev_dot == std::string::npos) ? host : host.substr(prev_dot + 1);
}
inline bool HostHasRegistryControlledDomain(base::StringPiece host,
                                            UnknownRegistryFilter /*unknown_filter*/,
                                            PrivateRegistryFilter /*private_filter*/) {
  auto dot = host.find('.');
  return dot != base::StringPiece::npos && dot > 0 && dot + 1 < host.size();
}
inline bool SameDomainOrHost(const GURL& gurl1, const GURL& gurl2, PrivateRegistryFilter filter) {
  return GetDomainAndRegistry(gurl1, filter) == GetDomainAndRegistry(gurl2, filter);
}
}  // namespace net::registry_controlled_domains
