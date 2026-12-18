import { Link } from "react-router-dom";
import { EmptyState } from "../Components/ui";

export default function NotFound() {
  return (
    <div className="page narrow">
      <EmptyState icon="help-circle" title="Page not found" action={<Link className="btn btn-primary" to="/">Go home</Link>}>
        The page you're looking for doesn't exist or has moved.
      </EmptyState>
    </div>
  );
}
