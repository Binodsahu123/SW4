#pragma once
namespace content {
class BrowserContext {
 public:
  virtual ~BrowserContext() = default;
  virtual bool IsOffTheRecord() const { return false; }
};
}  // namespace content
