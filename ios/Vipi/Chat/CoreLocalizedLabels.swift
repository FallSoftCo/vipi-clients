import Foundation
import VipiCore

extension CallMeUrgency {
    var localizedTitle: String {
        switch self {
        case .casual: return String(localized: "Casual")
        case .soon: return String(localized: "Soon")
        case .urgent: return String(localized: "Urgent")
        }
    }

    var localizedSubtitle: String {
        switch self {
        case .casual: return String(localized: "Quiet — no sound or buzz")
        case .soon: return String(localized: "Standard alert")
        case .urgent: return String(localized: "Priority callback ping")
        }
    }
}

extension CallMeTimingPreset {
    var localizedTitle: String {
        switch self {
        case .whenFree: return String(localized: "When free")
        case .in20Min: return String(localized: "In 20 min")
        case .after1Hr: return String(localized: "After 1 hr")
        case .freeFor30m: return String(localized: "Free for 30m")
        }
    }
}

extension CallMePayload {
    var localizedWindowSummary: String {
        switch window {
        case .whenFree:
            return String(localized: "When free")
        case .afterDelay:
            if let delayMin, delayMin >= 60 {
                let hours = delayMin / 60
                return hours == 1
                    ? String(localized: "After 1 hr")
                    : String(localized: "After \(hours) hr")
            }
            if let delayMin, delayMin > 0 {
                return String(localized: "In \(delayMin) min")
            }
            return String(localized: "Later")
        case .availableFor:
            if let delayMin, delayMin > 0 {
                return String(localized: "Free for \(delayMin)m")
            }
            return String(localized: "Free now")
        }
    }
}

extension TripStopCategory {
    var localizedDisplayName: String {
        switch self {
        case .transit: return String(localized: "Transit")
        case .stay: return String(localized: "Stay")
        case .food: return String(localized: "Food")
        case .activity: return String(localized: "Activity")
        case .pin: return String(localized: "Pin")
        }
    }
}

extension AvailabilityRSVP {
    var localizedDisplayName: String {
        switch self {
        case .yes: return String(localized: "Yes")
        case .maybe: return String(localized: "Maybe")
        case .no: return String(localized: "No")
        }
    }
}

extension PaymentProfileVisibilityScope {
    var localizedTitle: String {
        switch self {
        case .off: return String(localized: "Off")
        case .onSplitOnly: return String(localized: "On splits only")
        case .trustedContacts: return String(localized: "Trusted contacts")
        }
    }

    var localizedSubtitle: String {
        switch self {
        case .off:
            return String(
                localized: "Never shared automatically. You can still pay splits or enter a handle once."
            )
        case .onSplitOnly:
            return String(
                localized: "Included end-to-end encrypted only inside tab splits you create."
            )
        case .trustedContacts:
            return String(
                localized: "Shared end-to-end encrypted with accepted contacts and approved groups."
            )
        }
    }
}

extension TabSplitMode {
    var localizedTitle: String {
        switch self {
        case .equal: return String(localized: "Equal")
        case .custom: return String(localized: "Custom")
        case .receipt: return String(localized: "Receipt")
        }
    }
}

extension GroupRole {
    var localizedLabel: String {
        switch self {
        case .owner: return String(localized: "Owner")
        case .admin: return String(localized: "Admin")
        case .member: return String(localized: "Member")
        }
    }
}
