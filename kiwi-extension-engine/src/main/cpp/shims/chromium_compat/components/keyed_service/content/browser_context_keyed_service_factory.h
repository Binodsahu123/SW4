#pragma once
#include "components/keyed_service/core/keyed_service.h"
#include "content/public/browser/browser_context.h"
#include <memory>
#include <unordered_map>

class BrowserContextDependencyManager {
 public:
  static BrowserContextDependencyManager* GetInstance() {
    static BrowserContextDependencyManager mgr;
    return &mgr;
  }
};

class BrowserContextKeyedServiceFactory {
 public:
  BrowserContextKeyedServiceFactory(const char* /*name*/, BrowserContextDependencyManager* /*mgr*/) {}
  virtual ~BrowserContextKeyedServiceFactory() = default;
  KeyedService* GetServiceForBrowserContext(content::BrowserContext* context, bool create) {
    auto it = services_.find(context);
    if (it != services_.end()) return it->second.get();
    if (!create) return nullptr;
    auto svc = std::unique_ptr<KeyedService>(BuildServiceInstanceFor(context));
    KeyedService* raw = svc.get();
    services_[context] = std::move(svc);
    return raw;
  }
 protected:
  virtual KeyedService* BuildServiceInstanceFor(content::BrowserContext* context) const = 0;
  virtual content::BrowserContext* GetBrowserContextToUse(content::BrowserContext* context) const { return context; }
  void DependsOn(BrowserContextKeyedServiceFactory* /*other*/) {}
 private:
  std::unordered_map<content::BrowserContext*, std::unique_ptr<KeyedService>> services_;
};
