import { Link } from "react-router-dom";
import { relativeDate, SUITABILITY } from "../lib/format";
import Icon from "./Icon";
import { Badge } from "./ui";

export default function ScanListItem({ scan, onDelete }) {
  const status = SUITABILITY[scan.suitabilityStatus] ?? SUITABILITY.insufficient_information;
  return (
    <li className="scan-item">
      <Link to={`/scans/${scan.id}`} className="scan-item-link">
        <span className="scan-thumb">
          {scan.thumbnailData ? <img src={scan.thumbnailData} alt="" /> : <Icon name="package" size={22} />}
        </span>
        <span className="scan-item-body">
          <span className="scan-item-title">{scan.productName}</span>
          <span className="scan-item-meta">
            {scan.categoryLabel} · {relativeDate(scan.scannedAt)}
          </span>
          <span className="scan-item-badges">
            <Badge tone={status.tone} icon={status.icon}>
              {status.label}
            </Badge>
            {scan.harmfulCount > 0 && <Badge tone="bad">{scan.harmfulCount} flagged</Badge>}
            {scan.concernCount > 0 && <Badge tone="warn">{scan.concernCount} to check</Badge>}
          </span>
        </span>
        <Icon name="chevron-right" size={20} className="scan-item-chevron" />
      </Link>
      {onDelete && (
        <button className="icon-btn scan-item-delete" onClick={() => onDelete(scan)} aria-label={`Delete ${scan.productName}`}>
          <Icon name="trash" size={18} />
        </button>
      )}
    </li>
  );
}
