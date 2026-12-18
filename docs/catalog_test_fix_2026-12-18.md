# Biller catalog test fix – 2026-12-18

## Problem

`BillerCatalogServiceTest.activeBillerListingDoesNotExposeDisabledServices` failed because `listActiveBillers()` excluded an active biller whenever all of its services were disabled. The test contract expects the active biller to remain discoverable while exposing an empty `services` list.

## Change

Removed the extra filter that excluded billers with no active services. The service list is still filtered to active services when constructing each returned `BillerDefinition`. Disabled billers remain excluded by `BillerDefinition::active`.

## Expected behavior

- Active biller + active services: biller and active services are returned.
- Active biller + all services disabled: biller is returned with an empty services list.
- Disabled biller: biller is not returned.

Only Member 3 catalog behavior was changed for this fix. No Member 1 files were modified.
